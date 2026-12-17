package com.crazyalpaca.ai

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var scanner: GameScanner

    companion object {
        private const val REQUEST_CAPTURE = 100
        const val EXTRA_REQUEST_CAPTURE = "request_capture_from_overlay"
        @Volatile private var sharedScanner: GameScanner? = null

        fun getSharedScanner(): GameScanner {
            return sharedScanner ?: synchronized(this) {
                sharedScanner ?: GameScanner(GameController(), GameConfig()).also {
                    sharedScanner = it
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scanner = getSharedScanner()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(30, 30, 30, 30)
            setBackgroundColor(Color.rgb(15, 20, 35))
        }
        val title = TextView(this).apply {
            text = "CRAZY ALPACA AI"
            textSize = 28f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "READY • LAYERED TILE DETECTOR"
            textSize = 16f
            setTextColor(Color.GREEN)
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
        }

        val capture = Button(this).apply {
            text = "1 • ENABLE SCREEN CAPTURE"
            setOnClickListener { requestScreenCapture() }
        }
        val accessibility = Button(this).apply {
            text = "2 • ENABLE AUTO TAP"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                status.text = "Turn on Crazy Alpaca AI under Downloaded apps"
            }
        }
        val scan = Button(this).apply {
            text = "SCAN ONLY"
            setOnClickListener {
                if (ScreenCaptureService.getLatestFrame() == null) {
                    status.text = "ENABLE SCREEN CAPTURE FIRST"
                    requestScreenCapture()
                    return@setOnClickListener
                }
                scanner.start(false)
                status.text = "SCANNING • AUTO TAP OFF"
            }
        }
        val auto = Button(this).apply {
            text = "3 • START FULL AUTO"
            setOnClickListener {
                if (ScreenCaptureService.getLatestFrame() == null) {
                    status.text = "ENABLE SCREEN CAPTURE FIRST"
                    requestScreenCapture()
                    return@setOnClickListener
                }
                if (AlpacaAccessibilityService.instance == null) {
                    status.text = "ENABLE ACCESSIBILITY FIRST"
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    return@setOnClickListener
                }
                scanner.start(true)
                status.text = "AUTO PLAY RUNNING • WATCH THE GAME"
            }
        }
        val stop = Button(this).apply {
            text = "■  STOP AUTO PLAY"
            textSize = 18f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(210, 35, 45))
            minHeight = 58
            isAllCaps = true
            setOnClickListener {
                scanner.stop()
                status.text = "STOPPED • AUTO TAP DISABLED"
            }
        }

        scanner.setListener(object : GameScanner.ScanListener {
            override fun onScreenCaptured(bitmap: android.graphics.Bitmap) {
                status.text = "SCREEN OK • " + bitmap.width + " × " + bitmap.height
            }
            override fun onScanError(message: String) { status.text = message }
            override fun onAutoMove(message: String) { status.text = message }
        })

        root.addView(title)
        root.addView(status)
        // Keep the emergency stop control at the top of the control stack.
        root.addView(stop, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 64
        ))
        root.addView(capture)
        root.addView(accessibility)
        root.addView(scan)
        root.addView(auto)
        setContentView(root)

        if (intent.getBooleanExtra(EXTRA_REQUEST_CAPTURE, false)) {
            window.decorView.post {
                status.text = "ALLOW SCREEN CAPTURE TO CONTINUE"
                requestScreenCapture()
            }
        }
    }

    private fun requestScreenCapture() {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_CAPTURE)
    }

    @Deprecated("Deprecated Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CAPTURE) return
        if (resultCode == RESULT_OK && data != null) {
            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            }
            try {
                startForegroundService(serviceIntent)
                status.text = "SCREEN CAPTURE STARTING • RETURN TO GAME"
            } catch (e: Exception) {
                status.text = "CAPTURE ERROR: " + (e.message ?: "unknown")
            }
        } else status.text = "SCREEN CAPTURE DENIED • TAP ENABLE AGAIN"
    }

    override fun onDestroy() {
        scanner.setListener(object : GameScanner.ScanListener {
            override fun onScreenCaptured(bitmap: android.graphics.Bitmap) {}
            override fun onScanError(message: String) {}
            override fun onAutoMove(message: String) {}
        })
        super.onDestroy()
    }
}
