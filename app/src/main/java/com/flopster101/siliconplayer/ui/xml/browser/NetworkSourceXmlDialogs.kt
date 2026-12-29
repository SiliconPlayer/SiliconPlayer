package com.flopster101.siliconplayer.ui.xml.browser

import android.content.Context
import android.content.res.ColorStateList
import android.text.InputType
import android.text.SpannableString
import android.text.method.PasswordTransformationMethod
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.core.widget.TextViewCompat
import androidx.core.widget.doAfterTextChanged
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.SmbDiscoveredHost
import com.flopster101.siliconplayer.discoverSmbHostsOnLocalNetwork
import com.flopster101.siliconplayer.parseHttpSourceSpecFromInput
import com.google.android.material.card.MaterialCardView
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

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

    private enum class FieldInput(val variation: Int) {
        Text(InputType.TYPE_TEXT_VARIATION_NORMAL),
        Uri(InputType.TYPE_TEXT_VARIATION_URI),
        Username(InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS),
        Password(InputType.TYPE_TEXT_VARIATION_PASSWORD)
    }

    fun showFolderEditor(
        context: Context,
        initial: FolderSourceInput? = null,
        onSave: (FolderSourceInput) -> Unit
    ): AlertDialog {
        val container = buildFormContainer(context)
        val etName = addField(container, "Folder name", initial?.title.orEmpty(), required = true)
        val dialog = networkDialog(context)
            .setTitle(if (initial == null) "Create folder" else "Edit folder")
            .setView(scrollableBody(container))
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
        showEditor(dialog, container)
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
        val etPath = addField(container, "URL or path", initialPath, required = true, input = FieldInput.Uri)
        val dialog = networkDialog(context)
            .setTitle(if (editing) "Edit remote source" else "Add remote source")
            .setView(scrollableBody(container))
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
        showEditor(dialog, container)
        return dialog
    }

    fun showSmbEditor(
        context: Context,
        initial: SmbSourceInput? = null,
        scope: CoroutineScope,
        onSave: (SmbSourceInput) -> Unit
    ): AlertDialog {
        val container = buildFormContainer(context)
        val etTitle = addField(container, "Name (optional)", initial?.title.orEmpty())
        val etHost = addField(container, "Host", initial?.host.orEmpty(), required = true, input = FieldInput.Uri)
        val etShare = addField(container, "Share (optional)", initial?.share.orEmpty())
        val etPath = addField(container, "Path inside share (optional)", initial?.path.orEmpty())
        val etUser = addField(container, "Username (optional)", initial?.username.orEmpty(), input = FieldInput.Username)
        val etPass = addField(container, "Password (optional)", initial?.password.orEmpty(), input = FieldInput.Password)

        val dialog = networkDialog(context)
            .setTitle(if (initial == null) "Add SMB share" else "Edit SMB share")
            .setView(scrollableBody(container))
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Scan", null)
            .setPositiveButton(if (initial == null) "Add" else "Save", null)
            .create()
        showEditor(dialog, container)
        val confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        confirm.isEnabled = !etHost.text.isNullOrBlank()
        etHost.doAfterTextChanged { confirm.isEnabled = !it.isNullOrBlank() }
        val scan = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
        val cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        val buttonRow = scan.parent as ViewGroup
        if (cancel.parent == buttonRow) {
            buttonRow.removeView(scan)
            buttonRow.addView(scan, buttonRow.indexOfChild(cancel))
        }
        scan.setOnClickListener {
            container.requestFocus()
            dialog.hide()
            showSmbHostScanDialog(
                context = context,
                scope = scope,
                onSelect = { etHost.setText(it) },
                onDismiss = { if (scope.isActive) dialog.show() }
            )
        }
        confirm.setOnClickListener {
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
        return dialog
    }

    fun showHttpEditor(
        context: Context,
        initial: HttpSourceInput? = null,
        onSave: (HttpSourceInput) -> Unit
    ): AlertDialog {
        val container = buildFormContainer(context)
        val etTitle = addField(container, "Name (optional)", initial?.title.orEmpty())
        val etUrl = addField(container, "Server URL", initial?.baseUrl.orEmpty(), required = true, input = FieldInput.Uri)
        val etUser = addField(container, "Username (optional)", initial?.username.orEmpty(), input = FieldInput.Username)
        val etPass = addField(container, "Password (optional)", initial?.password.orEmpty(), input = FieldInput.Password)
        val checkRoot = MaterialCheckBox(context).apply {
            text = "Treat URL directory as browser root"
            isChecked = initial?.treatAsRoot ?: true
            minHeight = context.dp(48)
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_BodyMedium)
            setTextColor(color(this, com.google.android.material.R.attr.colorOnSurface))
        }
        container.addView(checkRoot, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        val errorMessage = TextView(context).apply {
            text = "Enter a valid http:// or https:// URL."
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_BodySmall)
            setTextColor(color(this, androidx.appcompat.R.attr.colorError))
            isVisible = false
        }
        container.addView(errorMessage)

        val dialog = networkDialog(context)
            .setTitle(if (initial == null) "Add HTTP/HTTPS server" else "Edit HTTP/HTTPS server")
            .setView(scrollableBody(container))
            .setNegativeButton("Cancel", null)
            .setPositiveButton(if (initial == null) "Add" else "Save", null)
            .create()
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            fun update() {
                val url = etUrl.text?.toString()?.trim().orEmpty()
                button.isEnabled = parseHttpSourceSpecFromInput(url) != null
                errorMessage.isVisible = url.isNotEmpty() && !button.isEnabled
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
        showEditor(dialog, container)
        return dialog
    }

    fun showAuthDialog(
        context: Context,
        title: String,
        errorMessage: String?,
        initialUsername: String,
        allowRemember: Boolean = true,
        initialRemember: Boolean = true,
        onCancel: () -> Unit = {},
        onConfirm: (username: String?, password: String?, remember: Boolean) -> Unit
    ): AlertDialog {
        val container = buildFormContainer(context)
        if (!errorMessage.isNullOrBlank()) {
            val banner = MaterialCardView(context).apply {
                setCardBackgroundColor(color(this, com.google.android.material.R.attr.colorErrorContainer))
                radius = context.dp(12).toFloat()
                cardElevation = 0f
                strokeWidth = 0
            }
            val row = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                orientation = LinearLayout.HORIZONTAL
                setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
            }
            val icon = ImageView(context).apply {
                setImageResource(R.drawable.ic_info)
                ImageViewCompat.setImageTintList(
                    this,
                    ColorStateList.valueOf(color(this, androidx.appcompat.R.attr.colorError))
                )
            }
            row.addView(icon, LinearLayout.LayoutParams(context.dp(20), context.dp(20)))
            val msg = TextView(context).apply {
                text = errorMessage
                TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_BodyMedium)
                setTextColor(color(this, androidx.appcompat.R.attr.colorError))
            }
            row.addView(msg, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = context.dp(10)
            })
            banner.addView(row)
            container.addView(banner, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = context.dp(12)
            })
        }
        val etUser = addField(container, "Username", initialUsername, input = FieldInput.Username)
        val etPass = addField(container, "Password", "", input = FieldInput.Password)
        val checkRemember = if (allowRemember) {
            MaterialCheckBox(context).apply {
                text = "Remember password"
                isChecked = initialRemember
                minHeight = context.dp(48)
                TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_BodyMedium)
                setTextColor(color(this, com.google.android.material.R.attr.colorOnSurface))
            }.also {
                container.addView(it, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        } else {
            null
        }
        var confirmed = false
        val dialog = networkDialog(context)
            .setTitle(title)
            .setView(scrollableBody(container))
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Continue", null)
            .create()
        dialog.setOnShowListener {
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            fun update() {
                button.isEnabled = !etUser.text?.toString().isNullOrBlank() ||
                    !etPass.text?.toString().isNullOrBlank()
            }
            update()
            etUser.doAfterTextChanged { update() }
            etPass.doAfterTextChanged { update() }
            button.setOnClickListener {
                confirmed = true
                val user = etUser.text?.toString()?.trim().takeUnless { it.isNullOrBlank() }
                val pass = etPass.text?.toString()?.trim().takeUnless { it.isNullOrBlank() }
                dialog.dismiss()
                onConfirm(user, pass, checkRemember?.isChecked ?: false)
            }
        }
        dialog.setOnDismissListener {
            if (!confirmed) onCancel()
        }
        showEditor(dialog, container)
        return dialog
    }

    private fun showSmbHostScanDialog(
        context: Context,
        scope: CoroutineScope,
        onSelect: (String) -> Unit,
        onDismiss: () -> Unit
    ) {
        val container = buildFormContainer(context)
        val progressRow = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            setPadding(0, context.dp(8), 0, context.dp(8))
        }
        val progress = CircularProgressIndicator(context).apply {
            isIndeterminate = true
            indicatorSize = context.dp(22)
            trackThickness = context.dp(2.2f)
        }
        progressRow.addView(progress, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        container.addView(progressRow, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        val status = TextView(context).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_BodySmall)
            isVisible = false
        }
        container.addView(status)
        val entries = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        container.addView(entries, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        val dialog = networkDialog(context)
            .setTitle("Scan SMB hosts")
            .setView(scrollableBody(container))
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Refresh", null)
            .create()
        var scanJob: Job? = null
        fun startScan() {
            scanJob?.cancel()
            progressRow.isVisible = entries.childCount == 0
            status.isVisible = false
            scanJob = scope.launch {
                val result = withContext(Dispatchers.IO) { discoverSmbHostsOnLocalNetwork() }
                if (!dialog.isShowing) return@launch
                progressRow.isVisible = false
                entries.removeAllViews()
                result.onSuccess { hosts ->
                    status.isVisible = hosts.isEmpty()
                    status.text = "No hosts found on the local network."
                    status.setTextColor(color(status, com.google.android.material.R.attr.colorOnSurfaceVariant))
                    hosts.forEach { host ->
                        addScanResult(entries, host) {
                            onSelect(host.connectionHost)
                            dialog.dismiss()
                        }
                    }
                }.onFailure { error ->
                    status.text = error.message?.takeIf { it.isNotBlank() } ?: "Unable to scan hosts."
                    status.setTextColor(color(status, androidx.appcompat.R.attr.colorError))
                    status.isVisible = true
                }
            }
        }
        dialog.setOnDismissListener {
            scanJob?.cancel()
            onDismiss()
        }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { startScan() }
        startScan()
    }

    private fun addScanResult(parent: LinearLayout, host: SmbDiscoveredHost, onClick: () -> Unit) {
        val context = parent.context
        val card = MaterialCardView(context).apply {
            setCardBackgroundColor(color(this, com.google.android.material.R.attr.colorSurfaceContainerHigh))
            radius = context.dp(24).toFloat()
            cardElevation = 0f
            strokeWidth = 0
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(12), context.dp(10), context.dp(12), context.dp(10))
        }
        row.addView(TextView(context).apply {
            text = host.hostName
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_BodyLarge)
            setTextColor(color(this, com.google.android.material.R.attr.colorOnSurface))
        })
        val subtitle = TextView(context).apply {
            text = if (host.mdnsHostName.isNullOrBlank()) host.ipAddress else "${host.mdnsHostName} • ${host.ipAddress}"
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_SiliconPlayer_BodySmall)
            setTextColor(color(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
        }
        row.addView(subtitle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dp(2)
        })
        card.addView(row)
        parent.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            if (parent.childCount > 0) topMargin = context.dp(8)
        })
    }

    private fun networkDialog(context: Context): MaterialAlertDialogBuilder {
        val builder = MaterialAlertDialogBuilder(context)
        return builder.setBackground(MaterialShapeDrawable(
            ShapeAppearanceModel.builder().setAllCornerSizes(context.dp(28).toFloat()).build()
        ).apply {
            fillColor = ColorStateList.valueOf(
                MaterialColors.getColor(builder.context, com.google.android.material.R.attr.colorSurfaceContainerHigh, 0)
            )
        })
    }

    private fun buildFormContainer(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isFocusableInTouchMode = true
        setPaddingRelative(context.dp(24), context.dp(6), context.dp(36), 0)
    }

    private fun scrollableBody(content: LinearLayout): ScrollView {
        val context = content.context
        return object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cap = (resources.displayMetrics.heightPixels * 0.58f).roundToInt()
                val maxHeight = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
                    cap
                } else {
                    minOf(cap, MeasureSpec.getSize(heightMeasureSpec))
                }
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST))
            }
        }.apply {
            addView(content)
        }
    }

    private fun showEditor(dialog: AlertDialog, container: LinearLayout) {
        container.requestFocus()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        dialog.show()
    }

    private fun addField(
        parent: LinearLayout,
        label: String,
        value: String,
        required: Boolean = false,
        input: FieldInput = FieldInput.Text
    ): TextInputEditText {
        val context = parent.context
        val corner = context.dp(28).toFloat()
        val field = TextInputLayout(context, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply {
            hint = if (required) SpannableString("$label *").apply {
                setSpan(ForegroundColorSpan(color(parent, androidx.appcompat.R.attr.colorError)), length - 1, length, 0)
            } else label
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            boxBackgroundColor = color(this, com.google.android.material.R.attr.colorSurfaceContainerHigh)
            setBoxCornerRadii(corner, corner, corner, corner)
            val focusedColor = color(this, androidx.appcompat.R.attr.colorPrimary)
            val outlineColor = color(this, com.google.android.material.R.attr.colorOutlineVariant)
            setBoxStrokeColorStateList(ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                intArrayOf(focusedColor, outlineColor)
            ))
            if (input == FieldInput.Password) endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        }
        val editText = TextInputEditText(field.context).apply {
            val textTypeface = typeface
            inputType = InputType.TYPE_CLASS_TEXT or input.variation
            isSingleLine = true
            if (input == FieldInput.Password) {
                transformationMethod = PasswordTransformationMethod.getInstance()
            }
            typeface = textTypeface
            minHeight = context.dp(56)
            setText(value)
        }
        field.addView(editText, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        parent.addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            if (parent.childCount > 0) topMargin = context.dp(8)
        })
        return editText
    }

    private fun color(view: View, attribute: Int): Int = MaterialColors.getColor(view, attribute)

    private fun Context.dp(value: Number): Int = (value.toFloat() * resources.displayMetrics.density).roundToInt()
}
