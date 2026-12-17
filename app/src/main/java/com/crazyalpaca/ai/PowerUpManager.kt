package com.crazyalpaca.ai

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Reads the three small inventory badges beneath the tray and chooses only
 * conservative recovery powers. Button positions are normalized to the game
 * screen, so they scale with device resolution.
 */
class PowerUpManager {
    enum class Action { LIFT, MIX }

    data class Inventory(val lift: Int, val mix: Int, val hammer: Int)

    fun readInventory(frame: Bitmap): Inventory? {
        val centers = floatArrayOf(0.414f, 0.556f, 0.698f)
        val values = centers.map { x ->
            readBadgeDigit(frame, (frame.width * x).toInt(), (frame.height * 0.868f).toInt())
        }
        if (values.any { it == null }) return null
        return Inventory(values[0]!!, values[1]!!, values[2]!!)
    }

    /**
     * The left up-arrow power is reserved for a crowded tray; the middle
     * circular-arrow power is a recovery shuffle when no safe move exists.
     * The hammer is intentionally not auto-fired because the video does not
     * show its targeting/confirmation behaviour.
     */
    fun choose(inventory: Inventory, traySize: Int, safeMoveExists: Boolean): Action? {
        if (safeMoveExists) return null
        if (traySize >= 5 && inventory.lift > 0) return Action.LIFT
        if (inventory.mix > 0 && traySize <= 5) return Action.MIX
        if (traySize >= 5 && inventory.mix > 0) return Action.MIX
        return null
    }

    fun tapPoint(action: Action, width: Int, height: Int): Pair<Float, Float> {
        val x = when (action) {
            Action.LIFT -> 0.36f
            Action.MIX -> 0.50f
        }
        return Pair(width * x, height * 0.89f)
    }

    // The inventory badge is a dark circle with a small white digit. Compare
    // its glyph to the zero glyph seen in the reference UI; only a high-
    // confidence non-zero classification authorizes a power tap.
    private fun readBadgeDigit(frame: Bitmap, centerX: Int, centerY: Int): Int? {
        val halfW = (frame.width * 0.0165f).toInt().coerceAtLeast(5)
        val halfH = (frame.height * 0.0105f).toInt().coerceAtLeast(7)
        val left = (centerX - halfW).coerceAtLeast(0)
        val top = (centerY - halfH).coerceAtLeast(0)
        val right = (centerX + halfW + 1).coerceAtMost(frame.width)
        val bottom = (centerY + halfH + 1).coerceAtMost(frame.height)
        if (right - left < 8 || bottom - top < 10) return null

        val zeroRows = arrayOf(
            ".............", ".............", ".............", ".............",
            ".....#.......", "...####......", "...#..##.....",
            "...#...#.....", "...#...#.....", "...#...#.....",
            "...#...#.....", "...#..##.....", "....###......",
            ".............", ".............", ".............", "............."
        )
        var white = 0
        var mismatch = 0
        var total = 0
        for (y in 0 until 17) {
            for (x in 0 until 13) {
                val px = left + ((x + 0.5f) * (right - left) / 13f).toInt()
                val py = top + ((y + 0.5f) * (bottom - top) / 17f).toInt()
                val color = frame.getPixel(px.coerceIn(0, frame.width - 1), py.coerceIn(0, frame.height - 1))
                val isWhite = Color.red(color) > 175 && Color.green(color) > 175 && Color.blue(color) > 175
                val expected = zeroRows[y][x] == '#'
                if (isWhite) white++
                if (isWhite != expected) mismatch++
                total++
            }
        }
        if (white < 8) return null
        val zeroSimilarity = 1f - mismatch.toFloat() / total

        // Fail closed: the old fallback treated every unreadable or non-zero
        // glyph as "1", which could fire a recovery power when the counter was
        // actually zero. Until a positive digit is positively identified, do
        // not automate a power tap. Normal tile matching remains unaffected.
        return if (zeroSimilarity >= 0.94f) 0 else null
    }
}
