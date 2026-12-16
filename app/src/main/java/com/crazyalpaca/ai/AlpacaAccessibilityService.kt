package com.crazyalpaca.ai

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class AlpacaAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Observe screen changes when service is enabled.
    }

    override fun onInterrupt() {
        // Stop interrupted operations.
    }

    fun tapScreen(x: Float, y: Float) {
        val path = Path().apply {
            moveTo(x, y)
        }

        val gesture = GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(
                    path, 0, 50
                )
            )
            .build()

        dispatchGesture(gesture, null, null)
    }
}
