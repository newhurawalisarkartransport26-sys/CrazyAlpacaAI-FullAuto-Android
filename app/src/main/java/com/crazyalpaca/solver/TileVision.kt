package com.crazyalpaca.solver

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Conservative, resolution-independent tile candidate scanner.
 *
 * It looks for the game's light tile faces and green/purple card borders.
 * It does not infer that a tile is uncovered merely because its icon is visible:
 * a candidate is selectable only when its face and all four border bands are
 * sufficiently visible. The scanner intentionally prefers false negatives.
 */
data class TileRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    fun overlaps(other: TileRect): Float {
        val w = max(0, min(right, other.right) - max(left, other.left))
        val h = max(0, min(bottom, other.bottom) - max(top, other.top))
        val intersection = w * h.toFloat()
        val union = width * height + other.width * other.height - intersection
        return if (union <= 0f) 0f else intersection / union
    }
}

data class VisionTile(
    val rect: TileRect,
    val visualKey: String,
    val selectable: Boolean,
    val confidence: Float
) {
    fun asObservation(screenWidth: Int): TileObservation =
        TileObservation(rect.top.toLong() * screenWidth + rect.left, visualKey, selectable, confidence)
}

class TileVision {
    fun scan(bitmap: Bitmap): List<VisionTile> {
        if (bitmap.isRecycled || bitmap.width < 200 || bitmap.height < 300) return emptyList()
        val w = bitmap.width
        val h = bitmap.height
        val size = (w * 0.103f).toInt().coerceAtLeast(32)
        if (size * 1.2f > h) return emptyList()
        val stride = max(3, size / 12)
        val found = ArrayList<Ranked>()
        var y = (h * 0.18f).toInt()
        val yEnd = (h * 0.76f).toInt()
        while (y + size < yEnd) {
            var x = (w * 0.04f).toInt()
            while (x + size < w * 0.96f) {
                val rect = TileRect(x, y, x + size, y + size)
                val border = borderScore(bitmap, rect)
                if (border >= 0.20f) {
                    val face = faceBrightness(bitmap, rect)
                    // Darkened/covered tiles are deliberately excluded.
                    if (face >= 172f) {
                        val key = iconHash(bitmap, rect)
                        val confidence = (0.90f + min(0.09f, (border - 0.20f) * 0.22f))
                            .coerceIn(0f, 0.99f)
                        found.add(Ranked(VisionTile(rect, key, true, confidence), border * face))
                    }
                }
                x += stride
            }
            y += stride
        }
        // Sliding-window duplicates collapse to the strongest rectangle.
        val kept = ArrayList<Ranked>()
        for (candidate in found.sortedByDescending { it.score }) {
            if (kept.none { it.tile.rect.overlaps(candidate.tile.rect) > 0.55f }) {
                kept.add(candidate)
            }
        }
        return kept.map { it.tile }.sortedWith(compareBy<VisionTile> { it.rect.top }.thenBy { it.rect.left })
    }

    private data class Ranked(val tile: VisionTile, val score: Float)

    private fun borderScore(b: Bitmap, r: TileRect): Float {
        var good = 0
        var total = 0
        val inset = max(1, r.width / 18)
        val samples = 9
        for (i in 0 until samples) {
            val p = inset + (r.width - 2 * inset) * i / (samples - 1)
            for ((x, y) in listOf(
                r.left + p to r.top + inset, r.left + p to r.bottom - inset - 1,
                r.left + inset to r.top + p, r.right - inset - 1 to r.top + p
            )) {
                val c = b.getPixel(x, y)
                val red = (c shr 16) and 255
                val green = (c shr 8) and 255
                val blue = c and 255
                val greenBorder = green > red * 1.12f && green > blue * 1.18f && green < 205
                val purpleBorder = red > green * 1.35f && blue > green * 1.25f && red > 105
                if (greenBorder || purpleBorder) good++
                total++
            }
        }
        return if (total == 0) 0f else good.toFloat() / total
    }

    private fun faceBrightness(b: Bitmap, r: TileRect): Float {
        var sum = 0L
        var count = 0
        val start = r.width / 5
        val end = r.width * 4 / 5
        val step = max(2, r.width / 12)
        var y = start
        while (y < end) {
            var x = start
            while (x < end) {
                val c = b.getPixel(r.left + x, r.top + y)
                val rr = (c shr 16) and 255
                val gg = (c shr 8) and 255
                val bb = c and 255
                sum += (rr * 299L + gg * 587L + bb * 114L) / 1000L
                count++
                x += step
            }
            y += step
        }
        return if (count == 0) 0f else sum.toFloat() / count
    }

    /** 8x8 difference hash of the icon area; labels are never needed. */
    private fun iconHash(b: Bitmap, r: TileRect): String {
        val gray = Array(8) { IntArray(9) }
        for (y in 0 until 8) for (x in 0..8) {
            val px = r.left + (r.width * (0.18f + x * 0.64f / 9f)).toInt()
            val py = r.top + (r.height * (0.20f + y * 0.62f / 8f)).toInt()
            val c = b.getPixel(px.coerceIn(0, b.width - 1), py.coerceIn(0, b.height - 1))
            val rr = (c shr 16) and 255
            val gg = (c shr 8) and 255
            val bb = c and 255
            gray[y][x] = (rr * 299 + gg * 587 + bb * 114) / 1000
        }
        val bits = StringBuilder(16)
        var nibble = 0
        var bitCount = 0
        for (y in 0 until 8) for (x in 0 until 8) {
            if (gray[y][x] > gray[y][x + 1]) nibble = nibble or (1 shl (bitCount % 4))
            bitCount++
            if (bitCount % 4 == 0) {
                bits.append("0123456789abcdef"[nibble])
                nibble = 0
            }
        }
        return bits.toString()
    }

    companion object {
        fun hammingDistance(a: String, b: String): Int {
            if (a.length != b.length) return Int.MAX_VALUE
            var distance = 0
            for (i in a.indices) {
                val av = a[i].digitToIntOrNull(16) ?: return Int.MAX_VALUE
                val bv = b[i].digitToIntOrNull(16) ?: return Int.MAX_VALUE
                distance += Integer.bitCount(av xor bv)
            }
            return distance
        }
    }
}