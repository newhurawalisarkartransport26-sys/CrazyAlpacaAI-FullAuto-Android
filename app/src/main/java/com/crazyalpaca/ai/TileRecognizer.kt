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

    /**
     * Names used by the Crazy Alpaca board. These are valid template labels;
     * a name is only assigned when a matching visual template has been learned.
     * Without a reference crop, the recognizer keeps a visual_N identity rather
     * than guessing that a colour/shape is a particular object.
     */
    val supportedItemNames: List<String> = listOf(
        "diamond", "pea", "leaf", "carrot", "socks", "barbeque",
        "cake", "cotton", "fork", "glove", "cheese", "wool", "milk"
    )

    // Sample the centre of each tile to reduce contamination from neighbours.
    // A coarse colour/shape signature is more tolerant of small crop offsets.
    fun extractFeature(bitmap: Bitmap): TileFeature {
        require(bitmap.width > 0 && bitmap.height > 0)
        // Histogram descriptors survive the scale/crop differences between
        // board faces and the same artwork inside narrow tray slots.
        val globalHue = FloatArray(12)
        val spatialHue = FloatArray(48)
        val saturation = FloatArray(4)
        val brightness = FloatArray(4)
        // Coarse spatial luminance preserves icon silhouette/detail that a
        // colour histogram alone cannot distinguish between similar tiles.
        val luminance = FloatArray(16)
        var hueWeight = 0f
        val insetX = (bitmap.width * 0.12f).toInt()
        val insetY = (bitmap.height * 0.12f).toInt()
        val sampleW = (bitmap.width - insetX * 2).coerceAtLeast(1)
        val sampleH = (bitmap.height - insetY * 2).coerceAtLeast(1)
        val grid = 24
        for (row in 0 until grid) for (col in 0 until grid) {
            val x = (insetX + (col + 0.5f) * sampleW / grid).toInt().coerceIn(0, bitmap.width - 1)
            val y = (insetY + (row + 0.5f) * sampleH / grid).toInt().coerceIn(0, bitmap.height - 1)
            val pixel = bitmap.getPixel(x, y)
            val hsv = FloatArray(3)
            Color.colorToHSV(pixel, hsv)
            saturation[(hsv[1] * 4f).toInt().coerceIn(0, 3)]++
            brightness[(hsv[2] * 4f).toInt().coerceIn(0, 3)]++
            val gray = (Color.red(pixel) * 0.299f +
                Color.green(pixel) * 0.587f +
                Color.blue(pixel) * 0.114f) / 255f
            val lumCell = (row / 6) * 4 + (col / 6)
            luminance[lumCell] += gray
            if (hsv[1] > 0.12f) {
                val bin = ((hsv[0] / 360f) * 12f).toInt().coerceIn(0, 11)
                globalHue[bin] += hsv[1]
                val quadrant = (if (row >= 12) 2 else 0) + (if (col >= 12) 1 else 0)
                spatialHue[quadrant * 12 + bin] += hsv[1]
                hueWeight += hsv[1]
            }
        }
        if (hueWeight > 0f) {
            for (i in globalHue.indices) globalHue[i] /= hueWeight
            for (i in spatialHue.indices) spatialHue[i] /= hueWeight
        }
        val total = (grid * grid).toFloat()
        for (i in saturation.indices) {
            saturation[i] /= total
            brightness[i] /= total
        }
        val samplesPerLumCell = (grid / 4f) * (grid / 4f)
        for (i in luminance.indices) luminance[i] /= samplesPerLumCell
        return TileFeature(globalHue + spatialHue + saturation + brightness + luminance)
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

    // Match a tray crop only against identities already learned from the
    // board. Do not create new clusters from tray crops: their borders and
    // tray background would otherwise poison the board's visual prototypes.
    fun recognizeKnown(bitmap: Bitmap, threshold: Float = TRAY_MATCH_THRESHOLD): RecognitionResult? {
        if (clusters.isEmpty()) return null
        if (isDiamond(bitmap) && clusters.any { it.name == DIAMOND_NAME }) return RecognitionResult(DIAMOND_NAME, 0.99f)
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
                if ((red > 185 && green > 172 && blue > 118 && red >= green * 0.78f && green >= blue * 0.60f) || (red > 205 && green > 198 && blue > 178)) cream++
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
            if (isDiamond(bitmap)) {
                val existing = clusters.firstOrNull { it.name == DIAMOND_NAME }
                val feature = extractFeature(bitmap)
                if (existing == null) clusters.add(ClusterPrototype(DIAMOND_NAME, feature))
                else if (similarity(feature, existing.feature) >= PROTOTYPE_UPDATE_CONFIDENCE) {
                    existing.feature = feature
                    existing.samples++
                }
                return@mapIndexed RecognitionResult(DIAMOND_NAME, 0.99f, true)
            }
            val feature = extractFeature(bitmap)

            // Prefer a high-confidence named template when one exists. This
            // allows board and tray icons to share the same semantic identity.
            val namedMatches = templates
                .filter { it.name.lowercase() in supportedItemNames }
                .map { RecognitionResult(it.name.lowercase(), similarity(feature, it.feature)) }
                .sortedByDescending { it.confidence }
            val namedBest = namedMatches.firstOrNull()
            val namedSecond = namedMatches.getOrNull(1)
            if (namedBest != null && namedBest.confidence >= MIN_CONFIDENCE &&
                (namedSecond == null || namedBest.confidence - namedSecond.confidence >= MIN_MARGIN)
            ) {
                return@mapIndexed namedBest
            }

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

    private fun isDiamond(bitmap: Bitmap): Boolean {
        if (bitmap.width < 12 || bitmap.height < 12) return false
        val left = (bitmap.width * 0.22f).toInt()
        val right = (bitmap.width * 0.78f).toInt()
        val top = (bitmap.height * 0.20f).toInt()
        val bottom = (bitmap.height * 0.80f).toInt()
        var purple = 0
        var sampled = 0
        val stepX = (bitmap.width / 24).coerceAtLeast(1)
        val stepY = (bitmap.height / 24).coerceAtLeast(1)
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val hsv = FloatArray(3)
                Color.colorToHSV(bitmap.getPixel(x, y), hsv)
                if (hsv[0] in 245f..315f && hsv[1] > 0.34f && hsv[2] > 0.28f) purple++
                sampled++
                x += stepX
            }
            y += stepY
        }
        return sampled > 0 && purple.toFloat() / sampled >= DIAMOND_PURPLE_RATIO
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
        if (a.values.size != 84 || b.values.size != 84) return 0f
        fun overlap(from: Int, to: Int): Float {
            var score = 0f
            for (i in from until to) score += minOf(a.values[i], b.values[i])
            return score
        }
        var luminanceError = 0f
        for (i in 68 until 84) luminanceError += abs(a.values[i] - b.values[i])
        val luminanceSimilarity = 1f - luminanceError / 16f
        return (overlap(0, 12) * 0.20f +
            overlap(12, 60) * 0.45f +
            overlap(60, 64) * 0.10f +
            overlap(64, 68) * 0.10f +
            luminanceSimilarity * 0.15f).coerceIn(0f, 1f)
    }

    fun clearTemplates() = templates.clear()
    fun clearClusters() = clusters.clear()
    fun templateCount(): Int = templates.size
    fun templateNames(): List<String> = templates.map { it.name }
    fun clusterCount(): Int = clusters.size

    companion object {
        const val MIN_CONFIDENCE = 0.82f
        const val MIN_MARGIN = 0.025f
        const val CLUSTER_THRESHOLD = 0.70f
        const val MIN_CLUSTER_MARGIN = 0.012f
        const val MIN_ART_VARIANCE = 0.025f
        private const val MAX_PROTOTYPE_WEIGHT = 12
        private const val DIAMOND_NAME = "diamond"
        private const val DIAMOND_PURPLE_RATIO = 0.075f
        private const val PROTOTYPE_UPDATE_CONFIDENCE = 0.91f
        // Tray crops are smaller than board-face crops. Their descriptor confidence
        // is naturally lower, so use a calibrated lower threshold while retaining
        // a best-vs-second margin to avoid blindly assigning ambiguous icons.
        const val TRAY_MATCH_THRESHOLD = 0.60f
        private const val TRAY_MATCH_MARGIN = 0.006f
        private const val MIN_TILE_FACE_RATIO = 0.07f
        private const val MIN_COVERED_FACE_RATIO = 0.12f
    }
}
