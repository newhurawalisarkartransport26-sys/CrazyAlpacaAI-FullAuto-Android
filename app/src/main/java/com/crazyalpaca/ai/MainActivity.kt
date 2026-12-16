
package com.crazyalpaca.ai

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView

    private lateinit var controller: GameController
    private lateinit var scanner: GameScanner

    companion object {
        private const val REQUEST_CAPTURE = 100
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        controller = GameController()

        scanner = GameScanner(
            controller,
            GameConfig()
        )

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
            text = "READY"
            textSize = 18f
            setTextColor(Color.GREEN)
            gravity = Gravity.CENTER
        }

        val captureButton = Button(this).apply {
            text = "ENABLE SCREEN CAPTURE"

            setOnClickListener {
                requestScreenCapture()
            }
        }

        val startButton = Button(this).apply {
            text = "START SCANNING"

            setOnClickListener {
                if (ScreenCaptureService.getLatestFrame() == null) {
                    status.text = "ENABLE SCREEN CAPTURE FIRST"
                    return@setOnClickListener
                }

                scanner.start()
                status.text = "SCANNING GAME SCREEN"
            }
        }

        val stopButton = Button(this).apply {
            text = "STOP SCANNING"

            setOnClickListener {
                scanner.stop()
                status.text = "SCANNING STOPPED"
            }
        }

        scanner.setListener(object : GameScanner.ScanListener {

            override fun onScreenCaptured(
                bitmap: android.graphics.Bitmap
            ) {
                status.text = "SCREEN SCANNED SUCCESSFULLY"
            }

            override fun onScanError(message: String) {
                status.text = message
            }
        })

        root.addView(title)
        root.addView(status)
        root.addView(captureButton)
        root.addView(startButton)
        root.addView(stopButton)

        setContentView(root)
    }

    private fun requestScreenCapture() {

        val manager = getSystemService(
            Context.MEDIA_PROJECTION_SERVICE
        ) as MediaProjectionManager

        startActivityForResult(
            manager.createScreenCaptureIntent(),
            REQUEST_CAPTURE
        )
    }

    @Deprecated("Deprecated Android API")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(
            requestCode,
            resultCode,
            data
        )

        if (requestCode != REQUEST_CAPTURE) return

        if (resultCode == RESULT_OK && data != null) {

            val serviceIntent = Intent(
                this,
                ScreenCaptureService::class.java
            ).apply {
                putExtra(
                    ScreenCaptureService.EXTRA_RESULT_CODE,
                    resultCode
                )

                putExtra(
                    ScreenCaptureService.EXTRA_RESULT_DATA,
                    data
                )
            }

            try {
                startForegroundService(serviceIntent)
                status.text = "SCREEN CAPTURE ENABLED"
            } catch (e: Exception) {
                status.text = "ERROR: ${e.message}"
            }

        } else {
            status.text = "SCREEN CAPTURE DENIED"
        }
    }

    override fun onDestroy() {
        scanner.stop()
        super.onDestroy()
    }
}
