package com.crazyalpaca.solver

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

/**
 * Tap endpoint. It deliberately accepts only a list of exactly three points.
 * The vision pipeline must not call this until a triple is independently verified.
 */
class AlpacaAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    fun tapConfirmedTriple(points: List<Pair<Float, Float>>, screenWidth: Int, screenHeight: Int): Boolean {
        if (points.size != 3 || screenWidth <= 0 || screenHeight <= 0) return false
        if (points.any { (x, y) -> !x.isFinite() || !y.isFinite() || x !in 0f..screenWidth.toFloat() || y !in 0f..screenHeight.toFloat() }) return false
        points.forEachIndexed { index, point ->
            val path = Path().apply { moveTo(point.first, point.second) }
            val stroke = GestureDescription.StrokeDescription(path, index * 180L, 80L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            if (!dispatchGesture(gesture, null, null)) return false
        }
        return true
    }
}