
package com.crazyalpaca.ai

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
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

    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: View? = null
    private var overlayStatus: TextView? = null
    private var overlayWindowManager: WindowManager? = null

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
        showFloatingControls()
    }

    private fun showFloatingControls() {
        if (overlayView != null) return
        overlayWindowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 8, 10, 8)
            setBackgroundColor(Color.argb(235, 20, 28, 45))
        }
        overlayStatus = TextView(this).apply {
            text = "ALPACA"
            textSize = 12f
            setTextColor(Color.WHITE)
            setPadding(4, 4, 8, 4)
        }
        val start = Button(this).apply {
            text = "START"
            textSize = 11f
            setOnClickListener {
                if (ScreenCaptureService.getLatestFrame() == null) {
                    val captureIntent = Intent(applicationContext, MainActivity::class.java)
                    captureIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    captureIntent.putExtra(MainActivity.EXTRA_REQUEST_CAPTURE, true)
                    applicationContext.startActivity(captureIntent)
                    overlayStatus?.text = "ALLOW SCREEN CAPTURE"
                } else {
                    val scanner = MainActivity.getSharedScanner()
                    scanner.setListener(object : GameScanner.ScanListener {
                        override fun onScreenCaptured(bitmap: android.graphics.Bitmap) {}
                        override fun onScanError(message: String) { overlayStatus?.text = message }
                        override fun onAutoMove(message: String) { overlayStatus?.text = message.take(22) }
                    })
                    scanner.start(true)
                    overlayStatus?.text = "AUTO ON"
                }
            }
        }
        val speed = Button(this).apply {
            text = MainActivity.getSharedScanner().getSpeedLabel()
            textSize = 10f
            setOnClickListener {
                text = MainActivity.getSharedScanner().cycleSpeed()
                overlayStatus?.text = "SPEED CHANGED"
            }
        }
        val stop = Button(this).apply {
            text = "STOP"
            textSize = 11f
            setOnClickListener {
                MainActivity.getSharedScanner().stop()
                overlayStatus?.text = "STOPPED"
            }
        }
        panel.addView(overlayStatus)
        panel.addView(start)
        panel.addView(speed)
        panel.addView(stop)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 12
            y = 180
        }
        overlayStatus?.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f
            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x
                        startY = params.y
                        touchX = event.rawX
                        touchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = (startX - (event.rawX - touchX).toInt()).coerceAtLeast(0)
                        params.y = (startY + (event.rawY - touchY).toInt()).coerceAtLeast(0)
                        overlayWindowManager?.updateViewLayout(panel, params)
                        return true
                    }
                }
                return false
            }
        })
        try {
            overlayWindowManager?.addView(panel, params)
            overlayView = panel
        } catch (e: Exception) {
            Log.e(TAG, "Unable to show floating controls", e)
        }
    }

    private fun removeFloatingControls() {
        try {
            overlayView?.let { overlayWindowManager?.removeView(it) }
        } catch (_: Exception) {}
        overlayView = null
        overlayStatus = null
        overlayWindowManager = null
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
        val completed = AtomicBoolean(false)
        fun finish(success: Boolean, reason: String) {
            if (completed.compareAndSet(false, true)) {
                Log.d(TAG, "Gesture result=$success reason=$reason at ($x,$y)")
                callback?.invoke(success)
            }
        }

        if (Build.VERSION.SDK_INT < 24) {
            finish(false, "API below 24")
            return
        }
        if (!x.isFinite() || !y.isFinite() || x < 0f || y < 0f) {
            finish(false, "invalid screen coordinates")
            return
        }

        val dispatch = Runnable {
            try {
                val capabilities = serviceInfo.capabilities
                if (capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES == 0) {
                    finish(false, "gesture capability unavailable")
                    return@Runnable
                }

                val path = Path().apply { moveTo(x, y) }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0, 85))
                    .build()

                val accepted = dispatchGesture(
                    gesture,
                    object : GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            finish(true, "completed")
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            finish(false, "cancelled by Android")
                        }
                    },
                    mainHandler
                )
                if (!accepted) finish(false, "Android rejected dispatchGesture")
            } catch (e: Exception) {
                Log.e(TAG, "Gesture dispatch exception", e)
                finish(false, "exception: ${e.javaClass.simpleName}")
            }
        }

        if (Looper.myLooper() == Looper.getMainLooper()) dispatch.run()
        else mainHandler.post(dispatch)
    }

    override fun onDestroy() {
        removeFloatingControls()
        if (instance === this) {
            instance = null
        }

        super.onDestroy()
    }
}
