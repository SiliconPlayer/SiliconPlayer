package com.flopster101.siliconplayer.ui.xml.common

import android.graphics.Bitmap
import android.os.Build
import com.flopster101.siliconplayer.ui.visualization.computeBlurThumbArgb

internal class ArtworkBlurThumbnail {
    private var source: Bitmap? = null
    private var thumbnail: Bitmap? = null

    fun forArtwork(artwork: Bitmap): Bitmap? {
        if (source !== artwork || thumbnail == null) {
            source = artwork
            thumbnail = runCatching {
                val srcW = artwork.width
                val srcH = artwork.height
                val pixels = IntArray(srcW * srcH)
                val sw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    artwork.config == Bitmap.Config.HARDWARE
                ) {
                    artwork.copy(Bitmap.Config.ARGB_8888, false)
                } else artwork
                sw.getPixels(pixels, 0, srcW, 0, 0, srcW, srcH)
                if (sw !== artwork) sw.recycle()
                val thumb = computeBlurThumbArgb(pixels, srcW, srcH) ?: return@runCatching null
                Bitmap.createBitmap(
                    thumb.argb,
                    0,
                    thumb.width,
                    thumb.width,
                    thumb.height,
                    Bitmap.Config.ARGB_8888
                )
            }.getOrNull()
        }
        return thumbnail
    }
}
