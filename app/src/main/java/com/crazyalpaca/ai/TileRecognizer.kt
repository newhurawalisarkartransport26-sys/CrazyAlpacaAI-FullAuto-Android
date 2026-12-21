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

    private val clusters = mutableListOf<ClusterPrototype>()

    // Image-only descriptor: normalized spatial luminance preserves the icon
    // silhouette, while local HSV signatures distinguish pictures with similar
    // overall colours. No item catalogue or hand-written object names are used.
    fun extractFeature(bitmap: Bitmap): TileFeature {
        require(bitmap.width > 0 && bitmap.height > 0)
        val gray = FloatArray(256) // 16 x 16 normalized luminance map
        val sat = FloatArray(64)   // 8 x 8 local saturation
        val hueCos = FloatArray(64)
        val hueSin = FloatArray(64)
        val hueWeight = FloatArray(64)
        val insetX = (bitmap.width * 0.15f).toInt()
        val insetY = (bitmap.height * 0.15f).toInt()
        val sampleW = (bitmap.width - insetX * 2).coerceAtLeast(1)
        val sampleH = (bitmap.height - insetY * 2).coerceAtLeast(1)
        val grid = 32
        for (row in 0 until grid) for (col in 0 until grid) {
            val x = (insetX + (col + 0.5f) * sampleW / grid).toInt().coerceIn(0, bitmap.width - 1)
            val y = (insetY + (row + 0.5f) * sampleH / grid).toInt().coerceIn(0, bitmap.height - 1)
            val pixel = bitmap.getPixel(x, y)
            val r = Color.red(pixel) / 255f
            val g = Color.green(pixel) / 255f
            val b = Color.blue(pixel) / 255f
            val hsv = FloatArray(3)
            Color.colorToHSV(pixel, hsv)
            val grayIndex = (row / 2) * 16 + (col / 2)
            gray[grayIndex] += 0.299f * r + 0.587f * g + 0.114f * b
            val cell = (row / 4) * 8 + (col / 4)
            sat[cell] += hsv[1]
            val angle = Math.toRadians(hsv[0].toDouble())
            hueCos[cell] += kotlin.math.cos(angle).toFloat() * hsv[1]
            hueSin[cell] += kotlin.math.sin(angle).toFloat() * hsv[1]
            hueWeight[cell] += hsv[1]
        }
        for (i in gray.indices) gray[i] /= 4f
        for (i in sat.indices) {
            sat[i] /= 16f
            if (hueWeight[i] > 0.0001f) {
                hueCos[i] /= hueWeight[i]
                hueSin[i] /= hueWeight[i]
            }
        }
        return TileFeature(gray + sat + hueCos + hueSin)
    }

    // Match a tray crop only against identities already learned from the
    // board. Do not create new clusters from tray crops: their borders and
    // tray background would otherwise poison the board's visual prototypes.
    fun recognizeKnown(bitmap: Bitmap, threshold: Float = TRAY_MATCH_THRESHOLD): RecognitionResult? {
        if (clusters.isEmpty()) return null
        val feature = extractFeature(bitmap)
        val ranked = clusters.map {
            RecognitionResult(it.name, similarity(feature, it.feature))
        }.sortedByDescending { it.confidence }
        val best = ranked.firstOrNull() ?: return null
        val second = ranked.getOrNull(1)
        if (best.confidence < threshold) return null
        if (second != null && best.confidence - second.confidence < TRAY_MATCH_MARGIN) return null
        return best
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
                val warmCream = red > 185 && green > 172 && blue > 118 && red >= green * 0.78f && green >= blue * 0.60f
                val paleNeutral = red > 168 && green > 162 && blue > 148 &&
                    maxOf(red, green, blue) - minOf(red, green, blue) < 62
                val paleHighlight = red > 205 && green > 198 && blue > 178
                if (warmCream || paleNeutral || paleHighlight) cream++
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
                // Only let very strong matches update a prototype. A merely
                // acceptable match may be a different icon with similar colours;
                // learning from it would gradually merge unrelated tile types.
                if (best.confidence >= PROTOTYPE_UPDATE_CONFIDENCE) {
                    val old = cluster.feature.values
                    val fresh = feature.values
                    val n = cluster.samples.coerceAtMost(MAX_PROTOTYPE_WEIGHT).toFloat()
                    cluster.feature = TileFeature(
                        FloatArray(old.size) { i -> (old[i] * n + fresh[i]) / (n + 1f) }
                    )
                    cluster.samples += 1
                }
                name = best.name
                // Keep a borderline-but-plausible visual match in the same
                // identity group. The prior margin rejection silently removed
                // tiles whenever two prototypes were near-duplicates, making
                // a real three-of-a-kind look like only one or two tiles.
                confidence = best.confidence
            } else if (best == null || best.confidence < threshold) {
                val newName = "visual_" + (clusters.size + 1)
                clusters.add(ClusterPrototype(newName, feature))
                name = newName
                confidence = 1f
            } else {
                return@mapIndexed null
            }

            // BoardDetector only returns bright, exposed tile faces.
            RecognitionResult(name, confidence, true)
        }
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
        if (a.values.size != 448 || b.values.size != 448) return 0f
        fun meanAbs(from: Int, to: Int): Float {
            var error = 0f
            for (i in from until to) error += abs(a.values[i] - b.values[i])
            return error / (to - from)
        }
        val shapeSimilarity = 1f - meanAbs(0, 256)
        val saturationSimilarity = 1f - meanAbs(256, 320)
        val hueSimilarity = 1f - (meanAbs(320, 384) + meanAbs(384, 448)) * 0.5f
        return (shapeSimilarity * 0.48f + saturationSimilarity * 0.16f +
            hueSimilarity * 0.36f).coerceIn(0f, 1f)
    }
    /** Independent pairwise artwork check used before an automatic triple is trusted. */
    fun areVisuallySame(first: Bitmap, second: Bitmap, threshold: Float = TRIPLE_PROOF_THRESHOLD): Boolean {
        return similarity(extractFeature(first), extractFeature(second)) >= threshold
    }

    fun clearClusters() = clusters.clear()
    fun clusterCount(): Int = clusters.size

    companion object {
        const val MIN_CONFIDENCE = 0.72f
        const val MIN_MARGIN = 0.025f
        const val CLUSTER_THRESHOLD = 0.80f
        const val MIN_CLUSTER_MARGIN = 0.035f
        const val MIN_ART_VARIANCE = 0.025f
        private const val MAX_PROTOTYPE_WEIGHT = 8
        private const val PROTOTYPE_UPDATE_CONFIDENCE = 0.91f
        // Tray crops are smaller than board-face crops. Their descriptor confidence
        // is naturally lower, so use a calibrated lower threshold while retaining
        // a best-vs-second margin to avoid blindly assigning ambiguous icons.
        const val TRAY_MATCH_THRESHOLD = 0.72f
        const val TRIPLE_PROOF_THRESHOLD = 0.88f
        private const val TRAY_MATCH_MARGIN = 0.04f
        private const val MIN_TILE_FACE_RATIO = 0.07f
        private const val MIN_COVERED_FACE_RATIO = 0.12f
    }
}
