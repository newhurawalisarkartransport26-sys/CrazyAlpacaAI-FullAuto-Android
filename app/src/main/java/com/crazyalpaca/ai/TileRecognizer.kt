package com.crazyalpaca.ai

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.sqrt

/**
 * Perceptual tile matcher. It compares the central artwork rather than the
 * tile border, which makes it more tolerant of small screen-scale changes.
 *
 * Templates are learned from actual in-game crops; the recognizer deliberately
 * returns null when it has no reliable template instead of guessing.
 */
class TileRecognizer {

    data class TileFeature(val values: FloatArray)
    data class TileTemplate(val name: String, val feature: TileFeature)
    data class RecognitionResult(val name: String, val confidence: Float)

    private val templates = mutableListOf<TileTemplate>()

    fun extractFeature(bitmap: Bitmap): TileFeature {
        require(bitmap.width > 0 && bitmap.height > 0)
        val grid = 12
        val insetX = (bitmap.width * 0.15f).toInt()
        val insetY = (bitmap.height * 0.15f).toInt()
        val sampleWidth = (bitmap.width - insetX * 2).coerceAtLeast(1)
        val sampleHeight = (bitmap.height - insetY * 2).coerceAtLeast(1)
        val values = FloatArray(grid * grid * 4)
        var index = 0

        for (row in 0 until grid) {
            for (column in 0 until grid) {
                val x = (insetX + (column + 0.5f) * sampleWidth / grid)
                    .toInt().coerceIn(0, bitmap.width - 1)
                val y = (insetY + (row + 0.5f) * sampleHeight / grid)
                    .toInt().coerceIn(0, bitmap.height - 1)
                val pixel = bitmap.getPixel(x, y)
                val red = Color.red(pixel) / 255f
                val green = Color.green(pixel) / 255f
                val blue = Color.blue(pixel) / 255f
                // Luminance plus two chroma channels reduce sensitivity to
                // brightness shifts while retaining icon shape and colour.
                values[index++] = 0.299f * red + 0.587f * green + 0.114f * blue
                values[index++] = red - green
                values[index++] = green - blue
                values[index++] = blue - red
            }
        }
        return TileFeature(values)
    }

    fun addTemplate(name: String, bitmap: Bitmap) {
        require(name.isNotBlank())
        templates.removeAll { it.name == name }
        templates.add(TileTemplate(name, extractFeature(bitmap)))
    }

    fun recognize(bitmap: Bitmap): RecognitionResult? {
        if (templates.isEmpty()) return null
        val feature = extractFeature(bitmap)
        val ranked = templates.map {
            RecognitionResult(it.name, similarity(feature, it.feature))
        }.sortedByDescending { it.confidence }

        val best = ranked.firstOrNull() ?: return null
        val runnerUp = ranked.getOrNull(1)
        // Avoid confident-looking guesses when two templates are almost tied.
        if (best.confidence < MIN_CONFIDENCE) return null
        if (runnerUp != null &&
            best.confidence - runnerUp.confidence < MIN_MARGIN
        ) return null
        return best
    }

    private fun similarity(first: TileFeature, second: TileFeature): Float {
        if (first.values.size != second.values.size) return 0f
        var distance = 0f
        for (i in first.values.indices) {
            val difference = first.values[i] - second.values[i]
            distance += difference * difference
        }
        val rmse = sqrt(distance / first.values.size)
        return (1f - rmse / 1.25f).coerceIn(0f, 1f)
    }

    fun clearTemplates() = templates.clear()
    fun templateCount(): Int = templates.size
    fun templateNames(): List<String> = templates.map { it.name }

    companion object {
        const val MIN_CONFIDENCE = 0.88f
        const val MIN_MARGIN = 0.035f
    }
}
