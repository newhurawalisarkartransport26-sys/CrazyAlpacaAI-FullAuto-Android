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
    private val frameFeatures = java.util.IdentityHashMap<Bitmap, TileFeature>()

    // Image-only descriptor: normalized spatial luminance preserves the icon
    // silhouette, while local HSV signatures distinguish pictures with similar
    // overall colours. No item catalogue or hand-written object names are used.
    fun extractFeature(bitmap: Bitmap): TileFeature {
        require(bitmap.width > 0 && bitmap.height > 0)
        val gray = FloatArray(256)
        val sat = FloatArray(64)
        val hueCos = FloatArray(64)
        val hueSin = FloatArray(64)
        val hueWeight = FloatArray(64)
        // Board crops are close to square, but tray slot crops are much wider
        // than tall. Sampling the whole tray rectangle and stretching it to 16x16
        // distorts the icon and makes tray-to-board matches unreliable. Use the
        // centered square that contains the icon, then normalize both crop types
        // over the same geometry.
        val side = minOf(bitmap.width, bitmap.height)
        val inset = (side * 0.08f).toInt()
        val sampleSize = (side - inset * 2).coerceAtLeast(1)
        val insetX = (bitmap.width - side) / 2 + inset
        val insetY = (bitmap.height - side) / 2 + inset
        val sampleW = sampleSize
        val sampleH = sampleSize
        // One bitmap read and a 16x16 sample grid: the old 32x32 loop
        // allocated an HSV array and evaluated two trig functions per sample.
        // The descriptor keeps the same 16x16 + 8x8 + 8x8 + 8x8 layout.
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        for (row in 0 until 16) for (col in 0 until 16) {
            val x = (insetX + (col + 0.5f) * sampleW / 16).toInt().coerceIn(0, bitmap.width - 1)
            val y = (insetY + (row + 0.5f) * sampleH / 16).toInt().coerceIn(0, bitmap.height - 1)
            val pixel = pixels[y * bitmap.width + x]
            val r = Color.red(pixel) / 255f
            val g = Color.green(pixel) / 255f
            val bl = Color.blue(pixel) / 255f
            val max = maxOf(r, g, bl)
            val min = minOf(r, g, bl)
            val delta = max - min
            gray[row * 16 + col] = 0.299f * r + 0.587f * g + 0.114f * bl
            val cell = (row / 2) * 8 + (col / 2)
            val saturation = if (max <= 0.0001f) 0f else delta / max
            sat[cell] += saturation
            if (delta > 0.0001f) {
                val hue = when {
                    max == r -> 60f * (((g - bl) / delta) % 6f)
                    max == g -> 60f * (((bl - r) / delta) + 2f)
                    else -> 60f * (((r - g) / delta) + 4f)
                }
                val hueIndex = ((hue + 360f) % 360f).toInt().coerceIn(0, 359)
                hueCos[cell] += HUE_COS[hueIndex] * saturation
                hueSin[cell] += HUE_SIN[hueIndex] * saturation
                hueWeight[cell] += saturation
            }
        }
        for (i in sat.indices) {
            sat[i] *= 0.25f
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
        var bestName: String? = null
        var bestScore = Float.NEGATIVE_INFINITY
        var secondScore = Float.NEGATIVE_INFINITY
        for (cluster in clusters) {
            val score = similarity(feature, cluster.feature)
            if (score > bestScore) {
                secondScore = bestScore
                bestScore = score
                bestName = cluster.name
            } else if (score > secondScore) {
                secondScore = score
            }
        }
        val best = bestName?.let { RecognitionResult(it, bestScore) } ?: return null
        val hasSecond = secondScore > Float.NEGATIVE_INFINITY
        if (best.confidence < threshold) return null
        if (hasSecond && best.confidence - secondScore < TRAY_MATCH_MARGIN) return null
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
        frameFeatures.clear()
        if (bitmaps.isEmpty()) return emptyList()

        val present = bitmaps.map { isTilePresent(it) }

        return bitmaps.mapIndexed { index, bitmap ->
            if (!present[index]) return@mapIndexed null
            val feature = extractFeature(bitmap)
            frameFeatures[bitmap] = feature
            var bestName: String? = null
            var bestScore = Float.NEGATIVE_INFINITY
            var secondScore = Float.NEGATIVE_INFINITY
            for (cluster in clusters) {
                val score = similarity(feature, cluster.feature)
                if (score > bestScore) {
                    secondScore = bestScore
                    bestScore = score
                    bestName = cluster.name
                } else if (score > secondScore) {
                    secondScore = score
                }
            }
            val best = bestName?.let { RecognitionResult(it, bestScore) }
            val hasSecond = secondScore > Float.NEGATIVE_INFINITY
            val name: String
            val confidence: Float

            if (best != null && best.confidence >= threshold &&
                (!hasSecond || best.confidence - secondScore >= MIN_CLUSTER_MARGIN)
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
        val firstFeature = frameFeatures[first] ?: extractFeature(first)
        val secondFeature = frameFeatures[second] ?: extractFeature(second)
        return similarity(firstFeature, secondFeature) >= threshold
    }

    fun clearFrameCache() = frameFeatures.clear()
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
        private val HUE_COS = FloatArray(360) { kotlin.math.cos(Math.toRadians(it.toDouble())).toFloat() }
        private val HUE_SIN = FloatArray(360) { kotlin.math.sin(Math.toRadians(it.toDouble())).toFloat() }
    }
}
