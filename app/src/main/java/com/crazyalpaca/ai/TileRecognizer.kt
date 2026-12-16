package com.crazyalpaca.ai

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.sqrt

class TileRecognizer {
    data class TileFeature(val values: FloatArray)
    data class TileTemplate(val name: String, val feature: TileFeature)
    data class RecognitionResult(val name: String, val confidence: Float)
    private data class ClusterPrototype(val name: String, var feature: TileFeature, var samples: Int = 1)

    private val templates = mutableListOf<TileTemplate>()
    // Persist visual clusters across frames so tray-memory labels remain stable.
    private val clusters = mutableListOf<ClusterPrototype>()

    fun extractFeature(bitmap: Bitmap): TileFeature {
        require(bitmap.width > 0 && bitmap.height > 0)
        val grid = 12
        val ix = (bitmap.width * 0.15f).toInt()
        val iy = (bitmap.height * 0.15f).toInt()
        val sw = (bitmap.width - ix * 2).coerceAtLeast(1)
        val sh = (bitmap.height - iy * 2).coerceAtLeast(1)
        val values = FloatArray(grid * grid * 4)
        var k = 0
        for (r in 0 until grid) for (col in 0 until grid) {
            val x = (ix + (col + 0.5f) * sw / grid).toInt().coerceIn(0, bitmap.width - 1)
            val y = (iy + (r + 0.5f) * sh / grid).toInt().coerceIn(0, bitmap.height - 1)
            val p = bitmap.getPixel(x, y)
            val red = Color.red(p) / 255f
            val green = Color.green(p) / 255f
            val blue = Color.blue(p) / 255f
            values[k++] = 0.299f * red + 0.587f * green + 0.114f * blue
            values[k++] = red - green
            values[k++] = green - blue
            values[k++] = blue - red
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
        val f = extractFeature(bitmap)
        val ranked = templates.map { RecognitionResult(it.name, similarity(f, it.feature)) }
            .sortedByDescending { it.confidence }
        val best = ranked.firstOrNull() ?: return null
        val second = ranked.getOrNull(1)
        if (best.confidence < MIN_CONFIDENCE) return null
        if (second != null && best.confidence - second.confidence < MIN_MARGIN) return null
        return best
    }

    private fun hasVisualContent(feature: TileFeature): Boolean {
        var sum = 0f
        var sumSquares = 0f
        var count = 0
        var i = 0
        while (i < feature.values.size) {
            val value = feature.values[i]
            sum += value
            sumSquares += value * value
            count++
            i += 4
        }
        if (count == 0) return false
        val mean = sum / count
        val variance = (sumSquares / count - mean * mean).coerceAtLeast(0f)
        return sqrt(variance) >= MIN_ART_VARIANCE
    }

    fun recognizeBatch(bitmaps: List<Bitmap>, threshold: Float = CLUSTER_THRESHOLD): List<RecognitionResult?> {
        return bitmaps.map { bitmap ->
            val feature = extractFeature(bitmap)
            if (!hasVisualContent(feature)) return@map null
            val best = clusters.map { RecognitionResult(it.name, similarity(feature, it.feature)) }
                .maxByOrNull { it.confidence }
            if (best != null && best.confidence >= threshold) {
                val cluster = clusters.first { it.name == best.name }
                val old = cluster.feature.values
                val fresh = feature.values
                val n = cluster.samples.toFloat()
                val averaged = FloatArray(old.size) { i -> (old[i] * n + fresh[i]) / (n + 1f) }
                cluster.feature = TileFeature(averaged)
                cluster.samples += 1
                best
            } else {
                val name = "visual_" + (clusters.size + 1)
                clusters.add(ClusterPrototype(name, feature))
                RecognitionResult(name, 1f)
            }
        }
    }

    private fun similarity(a: TileFeature, b: TileFeature): Float {
        if (a.values.size != b.values.size) return 0f
        var d = 0f
        for (i in a.values.indices) {
            val delta = a.values[i] - b.values[i]
            d += delta * delta
        }
        return (1f - sqrt(d / a.values.size) / 1.25f).coerceIn(0f, 1f)
    }

    fun clearTemplates() = templates.clear()
    fun clearClusters() = clusters.clear()
    fun templateCount(): Int = templates.size
    fun templateNames(): List<String> = templates.map { it.name }
    fun clusterCount(): Int = clusters.size

    companion object {
        const val MIN_CONFIDENCE = 0.88f
        const val MIN_MARGIN = 0.035f
        const val CLUSTER_THRESHOLD = 0.94f
        const val MIN_ART_VARIANCE = 0.035f
    }
}
