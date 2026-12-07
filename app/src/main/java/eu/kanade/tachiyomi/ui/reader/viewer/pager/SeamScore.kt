package eu.kanade.tachiyomi.ui.reader.viewer.pager

import kotlin.math.abs
import kotlin.math.max

/** Compare adjacent scanlines, not overlapping image content. */
internal object SeamScore {
    fun eligible(width: Int, height: Int, nextWidth: Int, nextHeight: Int): Boolean =
        width > 0 && height >= width && nextWidth == width && nextHeight > 0 &&
            nextHeight.toLong() * 100 <= width.toLong() * 20 &&
            nextHeight.toLong() * 100 <= height.toLong() * 15 &&
            width.toLong() * (height.toLong() + nextHeight) <= 12_000_000L

    private fun channel(p: Int, shift: Int): Int {
        val alpha = p ushr 24
        val c = (p ushr shift) and 255
        return (c * alpha + 255 * (255 - alpha) + 127) / 255
    }

    private fun similar(bottom: IntArray, top: IntArray, fragmentHeight: Int): Boolean {
        if (bottom.isEmpty() || bottom.size != top.size) return false
        var total = 0L
        var close = 0
        var detail = 0L
        for (i in bottom.indices) {
            val a = bottom[i]
            val b = top[i]
            val r = abs(channel(a, 16) - channel(b, 16))
            val g = abs(channel(a, 8) - channel(b, 8))
            val bl = abs(channel(a, 0) - channel(b, 0))
            total += r + g + bl
            if (max(r, max(g, bl)) <= 35) close++
            if (i > 0) {
                val previous = bottom[i - 1]
                detail += abs(channel(a, 16) - channel(previous, 16)) +
                    abs(channel(a, 8) - channel(previous, 8)) +
                    abs(channel(a, 0) - channel(previous, 0))
            }
        }
        val n = bottom.size.toLong()
        if (detail < 3L * n && fragmentHeight.toLong() * 100 > n * 5) return false
        return total <= 18L * 3 * n && close.toLong() * 100 >= 85L * n
    }

    private fun distance(a: Int, b: Int): Int = max(
        abs(channel(a, 16) - channel(b, 16)),
        max(abs(channel(a, 8) - channel(b, 8)), abs(channel(a, 0) - channel(b, 0))),
    )

    /** A checkerboard can invert across a perfectly valid horizontal cut. */
    fun matches(
        bottom: IntArray,
        top: IntArray,
        fragmentHeight: Int,
        precedingRow: ((Int) -> IntArray?)? = null,
    ): Boolean {
        if (similar(bottom, top, fragmentHeight)) return true
        if (bottom.size != top.size || precedingRow == null) return false
        val n = bottom.size
        val edges = (1 until n).filter { distance(bottom[it], bottom[it - 1]) >= 70 }
        if (edges.size < 5) return false
        val runs = edges.zipWithNext { a, b -> b - a }.sorted()
        val tile = runs[runs.size / 2]
        if (tile <= 0 || tile > n / 6) return false
        if (runs.count { abs(it - tile) <= max(0, tile / 10) } * 100L < 90L * runs.size) return false
        if (!similar(bottom.copyOfRange(0, n - 2 * tile), bottom.copyOfRange(2 * tile, n), fragmentHeight)) return false
        if (!similar(bottom.copyOfRange(tile, n), top.copyOfRange(0, n - tile), fragmentHeight)) return false
        if (!similar(bottom.copyOfRange(0, n - tile), top.copyOfRange(tile, n), fragmentHeight)) return false
        val prior = precedingRow(tile) ?: return false
        return similar(prior, top, fragmentHeight)
    }
}
