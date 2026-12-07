package eu.kanade.tachiyomi.ui.reader.viewer.pager

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import okio.buffer
import okio.source
import tachiyomi.core.common.util.system.ImageUtil
import java.io.File
import java.io.InputStream

/** Creates a lossless, temporary display image without modifying either source image. */
internal object VerticalStitch {
    private fun bounds(open: () -> InputStream): BitmapFactory.Options =
        BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            open().use { BitmapFactory.decodeStream(it, null, this) }
        }

    private fun isStatic(open: () -> InputStream, options: BitmapFactory.Options): Boolean {
        if (options.outMimeType !in setOf("image/jpeg", "image/png", "image/webp")) return false
        return open().source().buffer().use { !ImageUtil.isAnimatedAndSupported(it) }
    }

    private fun decode(open: () -> InputStream): Bitmap? = open().use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        })
    }

    fun create(page: ReaderPage, next: ReaderPage, target: File): Boolean {
        val first = page.stream ?: return false
        val second = next.stream ?: return false
        val b = bounds(second)
        if (b.outWidth <= 0 || b.outHeight <= 0 || b.outHeight.toLong() * 5 > b.outWidth) return false
        val a = bounds(first)
        if (!SeamScore.eligible(a.outWidth, a.outHeight, b.outWidth, b.outHeight)) return false
        if (!isStatic(first, a) || !isStatic(second, b)) return false
        val top = decode(first) ?: return false
        try {
            val bottom = decode(second) ?: return false
            try {
                val w = top.width
                if (!SeamScore.eligible(w, top.height, bottom.width, bottom.height)) return false
                val last = IntArray(w)
                val start = IntArray(w)
                top.getPixels(last, 0, w, 0, top.height - 1, w, 1)
                bottom.getPixels(start, 0, w, 0, 0, w, 1)
                if (!SeamScore.matches(last, start, bottom.height) { offset ->
                        if (offset >= top.height) {
                            null
                        } else {
                            IntArray(w).also { top.getPixels(it, 0, w, 0, top.height - 1 - offset, w, 1) }
                        }
                    }
                ) return false
                val joined = Bitmap.createBitmap(w, top.height + bottom.height, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(joined)
                    canvas.drawBitmap(top, null, Rect(0, 0, w, top.height), null)
                    canvas.drawBitmap(bottom, null, Rect(0, top.height, w, joined.height), null)
                    return target.outputStream().buffered().use { joined.compress(Bitmap.CompressFormat.PNG, 100, it) }
                } finally {
                    joined.recycle()
                }
            } finally {
                bottom.recycle()
            }
        } finally {
            top.recycle()
        }
    }
}
