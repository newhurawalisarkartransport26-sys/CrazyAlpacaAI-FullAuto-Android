
package com.crazyalpaca.ai

import android.graphics.Bitmap
import kotlin.math.sqrt

class TileRecognizer {

    data class TileFeature(
        val values: FloatArray
    )

    data class TileTemplate(
        val name: String,
        val feature: TileFeature
    )

    data class RecognitionResult(
        val name: String,
        val confidence: Float
    )

    private val templates =
        mutableListOf<TileTemplate>()

    fun extractFeature(bitmap: Bitmap): TileFeature {

        val size = 3
        val values = mutableListOf<Float>()

        for (row in 0 until size) {
            for (column in 0 until size) {

                val x = (
                    (column + 0.5f) *
                    bitmap.width / size
                ).toInt().coerceIn(0, bitmap.width - 1)

                val y = (
                    (row + 0.5f) *
                    bitmap.height / size
                ).toInt().coerceIn(0, bitmap.height - 1)

                val pixel = bitmap.getPixel(x, y)

                values.add(
                    android.graphics.Color.red(pixel) / 255f
                )

                values.add(
                    android.graphics.Color.green(pixel) / 255f
                )

                values.add(
                    android.graphics.Color.blue(pixel) / 255f
                )
            }
        }

        return TileFeature(values.toFloatArray())
    }

    fun addTemplate(
        name: String,
        bitmap: Bitmap
    ) {
        templates.removeAll {
            it.name == name
        }

        templates.add(
            TileTemplate(
                name,
                extractFeature(bitmap)
            )
        )
    }

    fun recognize(
        bitmap: Bitmap
    ): RecognitionResult? {

        if (templates.isEmpty()) return null

        val feature = extractFeature(bitmap)

        val best = templates
            .map {
                RecognitionResult(
                    it.name,
                    similarity(feature, it.feature)
                )
            }
            .maxByOrNull {
                it.confidence
            }

        return best
    }

    private fun similarity(
        first: TileFeature,
        second: TileFeature
    ): Float {

        if (first.values.size != second.values.size) {
            return 0f
        }

        var distance = 0f

        for (i in first.values.indices) {
            val difference =
                first.values[i] - second.values[i]

            distance += difference * difference
        }

        val rmse = sqrt(
            distance / first.values.size
        )

        return (1f - rmse).coerceIn(0f, 1f)
    }

    fun clearTemplates() {
        templates.clear()
    }

    fun templateCount(): Int {
        return templates.size
    }
}
