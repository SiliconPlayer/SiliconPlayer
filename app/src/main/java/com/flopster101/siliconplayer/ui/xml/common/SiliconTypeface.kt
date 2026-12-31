package com.flopster101.siliconplayer.ui.xml.common

import android.graphics.Typeface
import android.os.Build
import android.widget.TextView
import com.google.android.material.appbar.CollapsingToolbarLayout
import java.util.concurrent.ConcurrentHashMap

object SiliconTypeface {
    private data class Key(
        val weight: Int,
        val expressiveRole: String?,
        val baseWeight: Int,
        val plainFamily: String
    )

    private val cache = ConcurrentHashMap<Key, Typeface>()

    fun resolve(
        weight: Int,
        expressiveRole: String? = null,
        baseWeight: Int = weight,
        plainFamily: String = "sans-serif"
    ): Typeface {
        val key = Key(weight, expressiveRole, baseWeight, plainFamily)
        cache[key]?.let { return it }
        val resolved = resolveUncached(weight, expressiveRole, baseWeight, plainFamily)
        cache[key] = resolved
        return resolved
    }

    private fun resolveUncached(
        weight: Int,
        expressiveRole: String?,
        baseWeight: Int,
        plainFamily: String
    ): Typeface {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (expressiveRole != null) {
                val base = Typeface.create("variable-$expressiveRole-emphasized", Typeface.NORMAL)
                val named = Typeface.create(base, baseWeight, false)
                if (named != Typeface.create(Typeface.DEFAULT, baseWeight, false)) {
                    return if (weight >= 600 && baseWeight < 600) {
                        Typeface.create(named, weight, false)
                    } else {
                        named
                    }
                }
            }
            val named = Typeface.create(plainFamily, Typeface.NORMAL)
            val base = if (plainFamily != "sans-serif" && named == Typeface.DEFAULT) {
                Typeface.create("sans-serif", Typeface.NORMAL)
            } else {
                named
            }
            return Typeface.create(base, weight, false)
        }
        return when {
            weight >= 600 -> Typeface.DEFAULT_BOLD
            weight >= 500 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> Typeface.DEFAULT
        }
    }

    fun applyWeight(
        view: TextView,
        weight: Int,
        expressiveRole: String? = null,
        baseWeight: Int = weight,
        plainFamily: String = "sans-serif"
    ) {
        val target = resolve(weight, expressiveRole, baseWeight, plainFamily)
        if (view.typeface === target && !view.paint.isFakeBoldText) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && view.fontVariationSettings != null) {
            view.fontVariationSettings = null
        }
        view.typeface = target
        view.paint.isFakeBoldText = false
    }

    fun applyToolbarWeights(toolbar: CollapsingToolbarLayout, weight: Int = 400) {
        toolbar.setExpandedTitleTypeface(resolve(weight, "headline-medium", 400))
        toolbar.setCollapsedTitleTypeface(resolve(weight, "title-large", 400))
    }
}
