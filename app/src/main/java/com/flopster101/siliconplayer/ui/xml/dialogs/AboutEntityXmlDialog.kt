package com.flopster101.siliconplayer.ui.xml.dialogs

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.flopster101.siliconplayer.AboutCatalog
import com.flopster101.siliconplayer.AboutEntity
import com.flopster101.siliconplayer.AboutEntityKind
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

internal object AboutEntityXmlDialog {

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun show(context: Context, entity: AboutEntity) {
        val density = context.resources.displayMetrics.density
        val maxBodyHeightPx = (context.resources.displayMetrics.heightPixels * 0.60f).toInt()
        val versionLabel = AboutCatalog.resolveVersion(entity.id)
        val licenseAssets = AboutCatalog.resolveLicenseAssets(entity.id)

        val onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0)
        val onSurfaceVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)
        val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0)
        val primaryContainer = MaterialColors.getColor(context, com.google.android.material.R.attr.colorPrimaryContainer, 0)
        val onPrimaryContainer = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimaryContainer, 0)

        val titleContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24, density), dp(24, density), dp(24, density), dp(12, density))
        }

        val nameView = TextView(context).apply {
            text = entity.name
            setTextAppearance(resolveAttr(context, com.google.android.material.R.attr.textAppearanceHeadlineSmall))
            setTextColor(onSurface)
        }
        titleContainer.addView(nameView)

        val badgeCard = MaterialCardView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6, density)
            }
            setCardBackgroundColor(primaryContainer)
            radius = dp(10, density).toFloat()
            cardElevation = 0f
            strokeWidth = 0
        }
        val badgeText = TextView(context).apply {
            text = if (entity.kind == AboutEntityKind.Core) "Core" else "Library"
            setTextAppearance(resolveAttr(context, com.google.android.material.R.attr.textAppearanceLabelMedium))
            setTextColor(onPrimaryContainer)
            setPadding(dp(10, density), dp(4, density), dp(10, density), dp(4, density))
        }
        badgeCard.addView(badgeText)
        titleContainer.addView(badgeCard)

        val scrollView = MaxHeightScrollView(context, maxBodyHeightPx).apply {
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = true
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
        }

        val bodyColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24, density), dp(4, density), dp(24, density), dp(8, density))
        }

        if (entity.description.isNotBlank()) {
            val descView = TextView(context).apply {
                text = entity.description
                setTextAppearance(resolveAttr(context, com.google.android.material.R.attr.textAppearanceBodyMedium))
                setTextColor(onSurface)
            }
            bodyColumn.addView(descView)
        }

        if (entity.author.isNotBlank()) {
            bodyColumn.addView(
                createInfoLine(
                    context = context,
                    density = density,
                    label = "Author",
                    value = entity.author,
                    labelColor = onSurfaceVariant,
                    valueColor = onSurface,
                    onClick = null
                )
            )
        }

        if (entity.license.isNotBlank()) {
            val clickableLicense = licenseAssets.isNotEmpty()
            bodyColumn.addView(
                createInfoLine(
                    context = context,
                    density = density,
                    label = "License",
                    value = entity.license,
                    labelColor = onSurfaceVariant,
                    valueColor = if (clickableLicense) primary else onSurface,
                    onClick = if (clickableLicense) {
                        { showLicenseText(context, entity, licenseAssets) }
                    } else {
                        null
                    }
                )
            )
        }

        if (!versionLabel.isNullOrBlank()) {
            bodyColumn.addView(
                createInfoLine(
                    context = context,
                    density = density,
                    label = "Version",
                    value = versionLabel,
                    labelColor = onSurfaceVariant,
                    valueColor = onSurface,
                    onClick = null
                )
            )
        }

        if (entity.links.isNotEmpty()) {
            val linksHeader = TextView(context).apply {
                text = "Upstream links"
                setTextAppearance(resolveAttr(context, com.google.android.material.R.attr.textAppearanceTitleSmall))
                setTextColor(onSurface)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(10, density)
                    bottomMargin = dp(4, density)
                }
            }
            bodyColumn.addView(linksHeader)

            entity.links.forEach { link ->
                val linkView = TextView(context).apply {
                    text = link.url
                    setTextAppearance(resolveAttr(context, com.google.android.material.R.attr.textAppearanceBodyMedium))
                    setTextColor(primary)
                    setPadding(0, dp(3, density), 0, dp(3, density))
                    background = resolveSelectableItemBackground(context)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)))
                        }.onFailure {
                            Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                bodyColumn.addView(linkView)
            }
        }

        scrollView.addView(bodyColumn)

        MaterialAlertDialogBuilder(context)
            .setCustomTitle(titleContainer)
            .setView(scrollView)
            .setPositiveButton("Close", null)
            .show()
    }

    fun showLicenseText(context: Context, entity: AboutEntity, assets: List<String>) {
        val density = context.resources.displayMetrics.density
        val maxBodyHeightPx = (context.resources.displayMetrics.heightPixels * 0.60f).toInt()
        val onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0)
        val onSurfaceVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)

        val container = MaxHeightScrollView(context, maxBodyHeightPx).apply {
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = true
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
            setPadding(dp(24, density), dp(8, density), dp(24, density), dp(8, density))
        }

        val hScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = true
            isFillViewport = true
        }

        val licenseTextView = TextView(context).apply {
            text = "Loading\u2026"
            setTextAppearance(resolveAttr(context, com.google.android.material.R.attr.textAppearanceBodySmall))
            setTextColor(onSurfaceVariant)
            setTextIsSelectable(true)
        }

        hScroll.addView(licenseTextView)
        container.addView(hScroll)

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(entity.name)
            .setView(container)
            .setPositiveButton("Close", null)
            .create()
        dialog.show()

        val appContext = context.applicationContext
        ioExecutor.execute {
            val loaded = readLicenseAssets(appContext, assets)
            mainHandler.post {
                if (dialog.isShowing) {
                    licenseTextView.typeface = Typeface.MONOSPACE
                    licenseTextView.setTextColor(onSurface)
                    licenseTextView.text = loaded
                }
            }
        }
    }

    private fun readLicenseAssets(context: Context, assets: List<String>): String {
        val parts = assets.mapNotNull { asset ->
            val content = runCatching {
                context.assets.open(asset).bufferedReader().use { it.readText() }
            }.getOrNull()?.trimEnd()
            if (content.isNullOrBlank()) {
                null
            } else if (assets.size == 1) {
                content
            } else {
                "===== ${asset.substringAfterLast('/')} =====\n\n$content"
            }
        }
        return parts.joinToString("\n\n").ifBlank { "License text unavailable." }
    }

    private fun createInfoLine(
        context: Context,
        density: Float,
        label: String,
        value: String,
        labelColor: Int,
        valueColor: Int,
        onClick: (() -> Unit)?
    ): View {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8, density)
            }
            if (onClick != null) {
                background = resolveSelectableItemBackground(context)
                isClickable = true
                isFocusable = true
                setPadding(0, dp(2, density), 0, dp(2, density))
                setOnClickListener { onClick() }
            }
            addView(
                TextView(context).apply {
                    text = label
                    setTextAppearance(resolveAttr(context, com.google.android.material.R.attr.textAppearanceLabelMedium))
                    setTextColor(labelColor)
                }
            )
            addView(
                TextView(context).apply {
                    text = value
                    setTextAppearance(resolveAttr(context, com.google.android.material.R.attr.textAppearanceBodyMedium))
                    setTextColor(valueColor)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(2, density)
                    }
                }
            )
        }
    }

    private fun resolveAttr(context: Context, attr: Int): Int {
        val tv = TypedValue()
        context.theme.resolveAttribute(attr, tv, true)
        return tv.resourceId
    }

    private fun resolveSelectableItemBackground(context: Context) = runCatching {
        val tv = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        context.getDrawable(tv.resourceId)
    }.getOrNull()

    private fun dp(value: Int, density: Float): Int = (value * density).toInt()

    private class MaxHeightScrollView(
        context: Context,
        private val maxHeightPx: Int
    ) : ScrollView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val bounded = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
            super.onMeasure(widthMeasureSpec, bounded)
        }
    }
}
