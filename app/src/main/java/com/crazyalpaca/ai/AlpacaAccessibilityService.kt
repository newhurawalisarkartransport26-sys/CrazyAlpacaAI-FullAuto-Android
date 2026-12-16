
package com.crazyalpaca.ai

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AlpacaAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "CrazyAlpacaAI"

        @Volatile
        var instance: AlpacaAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()

        instance = this

        serviceInfo = serviceInfo.apply {
            eventTypes =
                AccessibilityEvent.TYPES_ALL_MASK

            feedbackType =
                AccessibilityServiceInfo.FEEDBACK_GENERIC

            flags =
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS

            notificationTimeout = 100
        }

        Log.d(TAG, "Accessibility service connected")
    }

    override fun onAccessibilityEvent(
        event: AccessibilityEvent?
    ) {
        if (event == null) return

        val packageName = event.packageName?.toString()
            ?: return

        Log.d(
            TAG,
            "Screen event from: $packageName"
        )
    }

    override fun onInterrupt() {
        Log.d(TAG, "Accessibility interrupted")
    }

    fun getActiveRoot(): AccessibilityNodeInfo? {
        return rootInActiveWindow
    }

    fun tap(
        x: Float,
        y: Float,
        callback: ((Boolean) -> Unit)? = null
    ) {
        if (Build.VERSION.SDK_INT < 24) {
            callback?.invoke(false)
            return
        }

        val path = Path().apply {
            moveTo(x, y)
        }

        val stroke = GestureDescription.StrokeDescription(
            path,
            0,
            100
        )

        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        val result = dispatchGesture(
            gesture,
            object : GestureResultCallback() {

                override fun onCompleted(
                    gestureDescription: GestureDescription?
                ) {
                    callback?.invoke(true)
                }

                override fun onCancelled(
                    gestureDescription: GestureDescription?
                ) {
                    callback?.invoke(false)
                }
            },
            null
        )

        if (!result) {
            callback?.invoke(false)
        }
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }

        super.onDestroy()
    }
}
