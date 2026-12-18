package com.crazyalpaca.solver

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

/** Gesture endpoint. Only accepts a complete, independently verified triple. */
class AlpacaAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    fun tapConfirmedTriple(points: List<Pair<Float, Float>>, screenWidth: Int, screenHeight: Int): Boolean {
        if (points.size != 3 || screenWidth <= 0 || screenHeight <= 0) return false
        if (points.any { (x, y) -> !x.isFinite() || !y.isFinite() || x < 0f || y < 0f || x >= screenWidth || y >= screenHeight }) return false
        val builder = GestureDescription.Builder()
        points.forEachIndexed { index, (x, y) ->
            val path = Path().apply { moveTo(x, y) }
            builder.addStroke(GestureDescription.StrokeDescription(path, index * 220L, 90L))
        }
        return dispatchGesture(builder.build(), null, null)
    }
}