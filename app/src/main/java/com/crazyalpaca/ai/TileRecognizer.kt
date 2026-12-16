package com.crazyalpaca.ai

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Learns visual tile identities from the live board. It does not need semantic
 * labels (cheese, carrot, etc.); identical artwork receives the same stable ID.
 */
class TileRecognizer {
    data class TileFeature(val values: FloatArray)
    data class TileTemplate(val name: String, val feature: TileFeature)
    data class RecognitionResult(
        val name: String,
        val confidence: Float,
        val available: Boolean = true
    )
    private data class ClusterPrototype(
        val name: String,
        var feature: TileFeature,
        var samples: Int = 1
    )

    private val templates = mutableListOf<TileTemplate>()
    private val clusters = mutableListOf<ClusterPrototype>()

    // Sample the centre of each tile to reduce contamination from neighbours.
    // A coarse colour/shape signature is more tolerant of small crop offsets.
    fun extractFeature(bitmap: Bitmap): TileFeature {
        require(bitmap.width > 0 && bitmap.height > 0)
        val grid = 10
        val insetX = (bitmap.width * 0.18f).toInt()
        val insetY = (bitmap.height * 0.18f).toInt()
        val sampleW = (bitmap.width - insetX * 2).coerceAtLeast(1)
        val sampleH = (bitmap.height - insetY * 2).coerceAtLeast(1)
        val values = FloatArray(grid * grid * 4 + 16)
        var k = 0
        val hueHistogram = FloatArray(12)
        var hueWeight = 0f

        for (row in 0 until grid) {
            for (col in 0 until grid) {
                val x = (insetX + (col + 0.5f) * sampleW / grid)
                    .toInt().coerceIn(0, bitmap.width - 1)
                val y = (insetY + (row + 0.5f) * sampleH / grid)
                    .toInt().coerceIn(0, bitmap.height - 1)
                val pixel = bitmap.getPixel(x, y)
                val red = Color.red(pixel) / 255f
                val green = Color.green(pixel) / 255f
                val blue = Color.blue(pixel) / 255f
                val luminance = 0.299f * red + 0.587f * green + 0.114f * blue
                values[k++] = luminance
                values[k++] = red - green
                values[k++] = green - blue
                values[k++] = blue - red

                val hsv = FloatArray(3)
                Color.colorToHSV(pixel, hsv)
                val weight = hsv[1]
                val bin = ((hsv[0] / 360f) * hueHistogram.size)
                    .toInt().coerceIn(0, hueHistogram.lastIndex)
                hueHistogram[bin] += weight
                hueWeight += weight
            }
        }

        for (i in hueHistogram.indices) {
            values[k++] = if (hueWeight > 0f) hueHistogram[i] / hueWeight else 0f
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
        val ranked = templates.map { RecognitionResult(it.name, similarity(feature, it.feature)) }
            .sortedByDescending { it.confidence }
        val best = ranked.firstOrNull() ?: return null
        val second = ranked.getOrNull(1)
        if (best.confidence < MIN_CONFIDENCE) return null
        if (second != null && best.confidence - second.confidence < MIN_MARGIN) return null
        return best.copy(available = true)
    }

    /**
     * Empty board cells are green grass. Real tiles have a cream face or a
     * darkened covered face; this rejects empty grid positions before clustering.
     */
    fun isTilePresent(bitmap: Bitmap): Boolean {
        if (bitmap.width < 8 || bitmap.height < 8) return false
        val left = (bitmap.width * 0.13f).toInt()
        val top = (bitmap.height * 0.12f).toInt()
        val right = (bitmap.width * 0.87f).toInt().coerceAtLeast(left + 1)
        val bottom = (bitmap.height * 0.88f).toInt().coerceAtLeast(top + 1)
        val stepX = (bitmap.width / 30).coerceAtLeast(1)
        val stepY = (bitmap.height / 30).coerceAtLeast(1)
        var cream = 0
        var dark = 0
        var total = 0
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val pixel = bitmap.getPixel(x, y)
                val red = Color.red(pixel)
                val green = Color.green(pixel)
                val blue = Color.blue(pixel)
                if (red > 210 && green > 220 && blue > 160) cream++
                if (red < 160 && green < 180 && blue < 160) dark++
                total++
                x += stepX
            }
            y += stepY
        }
        if (total == 0) return false
        return cream.toFloat() / total >= MIN_TILE_FACE_RATIO ||
            dark.toFloat() / total >= MIN_COVERED_FACE_RATIO
    }

    fun recognizeBatch(
        bitmaps: List<Bitmap>,
        threshold: Float = CLUSTER_THRESHOLD
    ): List<RecognitionResult?> {
        if (bitmaps.isEmpty()) return emptyList()

        val present = bitmaps.map { isTilePresent(it) }
        val luminance = bitmaps.mapIndexed { index, bitmap ->
            if (present[index]) averageLuminance(bitmap) else Float.NaN
        }
        val visibilityCutoff = findDimLayerCutoff(luminance.filter { it.isFinite() })

        return bitmaps.mapIndexed { index, bitmap ->
            if (!present[index]) return@mapIndexed null
            val feature = extractFeature(bitmap)
            val ranked = clusters.map {
                RecognitionResult(it.name, similarity(feature, it.feature))
            }.sortedByDescending { it.confidence }

            val best = ranked.firstOrNull()
            val second = ranked.getOrNull(1)
            val name: String
            val confidence: Float

            if (best != null && best.confidence >= threshold &&
                (second == null || best.confidence - second.confidence >= MIN_CLUSTER_MARGIN)
            ) {
                val cluster = clusters.first { it.name == best.name }
                val old = cluster.feature.values
                val fresh = feature.values
                val n = cluster.samples.coerceAtMost(MAX_PROTOTYPE_WEIGHT).toFloat()
                cluster.feature = TileFeature(
                    FloatArray(old.size) { i -> (old[i] * n + fresh[i]) / (n + 1f) }
                )
                cluster.samples += 1
                name = best.name
                confidence = best.confidence
            } else if (best == null || best.confidence < NEW_CLUSTER_THRESHOLD) {
                val newName = "visual_" + (clusters.size + 1)
                clusters.add(ClusterPrototype(newName, feature))
                name = newName
                confidence = 1f
            } else {
                return@mapIndexed null
            }

            val available = visibilityCutoff == null ||
                luminance[index] >= visibilityCutoff
            RecognitionResult(name, confidence, available)
        }
    }

    private fun averageLuminance(bitmap: Bitmap): Float {
        val left = (bitmap.width * 0.12f).toInt()
        val top = (bitmap.height * 0.12f).toInt()
        val right = (bitmap.width * 0.88f).toInt().coerceAtLeast(left + 1)
        val bottom = (bitmap.height * 0.88f).toInt().coerceAtLeast(top + 1)
        var total = 0f
        var count = 0
        val stepX = (bitmap.width / 12).coerceAtLeast(1)
        val stepY = (bitmap.height / 12).coerceAtLeast(1)
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val pixel = bitmap.getPixel(x.coerceAtMost(bitmap.width - 1), y.coerceAtMost(bitmap.height - 1))
                total += (0.299f * Color.red(pixel) +
                    0.587f * Color.green(pixel) +
                    0.114f * Color.blue(pixel)) / 255f
                count++
                x += stepX
            }
            y += stepY
        }
        return if (count == 0) 0f else total / count
    }

    private fun findDimLayerCutoff(values: List<Float>): Float? {
        if (values.size < 6) return null
        var low = values.minOrNull() ?: return null
        var high = values.maxOrNull() ?: return null
        if (high - low < MIN_LAYER_BRIGHTNESS_GAP) return null

        repeat(12) {
            val middle = (low + high) / 2f
            var lowSum = 0f
            var highSum = 0f
            var lowCount = 0
            var highCount = 0
            values.forEach { value ->
                if (value < middle) {
                    lowSum += value
                    lowCount++
                } else {
                    highSum += value
                    highCount++
                }
            }
            if (lowCount > 0) low = lowSum / lowCount
            if (highCount > 0) high = highSum / highCount
        }

        var lowCount = 0
        var highCount = 0
        values.forEach { value ->
            if (value < (low + high) / 2f) lowCount++ else highCount++
        }
        // Require two real populations; one unusually dark icon must not be
        // mistaken for a covered layer.
        return if (high - low >= MIN_LAYER_BRIGHTNESS_GAP &&
            lowCount >= MIN_DIM_GROUP_SIZE && highCount >= MIN_DIM_GROUP_SIZE
        ) (low + high) / 2f else null
    }

    private fun hasVisualContent(feature: TileFeature): Boolean {
        var variance = 0f
        var count = 0
        var i = 0
        while (i < minOf(feature.values.size, 400)) {
            variance += feature.values[i] * feature.values[i]
            count++
            i += 4
        }
        return count > 0 && sqrt(variance / count) >= MIN_ART_VARIANCE
    }

    private fun similarity(a: TileFeature, b: TileFeature): Float {
        if (a.values.size != b.values.size) return 0f
        var distance = 0f
        for (i in a.values.indices) {
            val delta = a.values[i] - b.values[i]
            distance += delta * delta
        }
        return (1f - sqrt(distance / a.values.size) / 1.25f).coerceIn(0f, 1f)
    }

    fun clearTemplates() = templates.clear()
    fun clearClusters() = clusters.clear()
    fun templateCount(): Int = templates.size
    fun templateNames(): List<String> = templates.map { it.name }
    fun clusterCount(): Int = clusters.size

    companion object {
        const val MIN_CONFIDENCE = 0.86f
        const val MIN_MARGIN = 0.025f
        const val CLUSTER_THRESHOLD = 0.91f
        const val MIN_CLUSTER_MARGIN = 0.012f
        const val NEW_CLUSTER_THRESHOLD = 0.84f
        const val MIN_LAYER_BRIGHTNESS_GAP = 0.16f
        private const val MIN_DIM_GROUP_SIZE = 3
        const val MIN_ART_VARIANCE = 0.025f
        private const val MAX_PROTOTYPE_WEIGHT = 12
        private const val MIN_TILE_FACE_RATIO = 0.12f
        private const val MIN_COVERED_FACE_RATIO = 0.20f
    }
}
