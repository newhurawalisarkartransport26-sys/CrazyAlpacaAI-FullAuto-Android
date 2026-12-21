package com.crazyalpaca.ai

/**
 * Conservative geometry gate for live tile-face components.
 *
 * The detector works on exposed cream faces, not the full layered card.
 * Thin uncovered strips and icon fragments must never become tap targets.
 */
internal object VisibleFacePolicy {
    fun isPlausible(
        width: Int,
        height: Int,
        componentSamples: Int,
        boundingSamples: Int
    ): Boolean {
        if (width <= 0 || height <= 0 || componentSamples <= 0 || boundingSamples <= 0) return false
        val ratio = width.toFloat() / height.toFloat()
        if (ratio !in MIN_ASPECT_RATIO..MAX_ASPECT_RATIO) return false
        val fill = componentSamples.toFloat() / boundingSamples.toFloat()
        return fill >= MIN_COMPONENT_FILL && fill <= 1.05f
    }

    private const val MIN_ASPECT_RATIO = 0.68f
    private const val MAX_ASPECT_RATIO = 1.32f
    private const val MIN_COMPONENT_FILL = 0.24f
}
