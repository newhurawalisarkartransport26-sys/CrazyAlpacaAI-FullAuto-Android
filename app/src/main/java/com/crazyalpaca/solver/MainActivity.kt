package com.crazyalpaca.solver

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private val captureRequest = 701

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 28, 28, 28)
            setBackgroundColor(Color.rgb(17, 24, 39))
        }
        fun label(value: String, size: Float, color: Int) = TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            gravity = Gravity.CENTER; setPadding(0, 12, 0, 12)
        }
        root.addView(label("CRAZY ALPACA", 28f, Color.WHITE))
        root.addView(label("FULL AUTO · SAFE MATCH MODE", 16f, Color.rgb(120, 220, 170)))
        root.addView(label("Rule: exactly three identical, visible and selectable tiles. No pair moves. No guessing.", 17f, Color.WHITE))
        status = label("Screen capture: OFF\nTile recognition: NOT VALIDATED\nAutomatic tapping: LOCKED", 14f, Color.LTGRAY)
        root.addView(status)
        root.addView(Button(this).apply {
            text = "1 · ENABLE ACCESSIBILITY"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }, match())
        root.addView(Button(this).apply {
            text = "2 · START SCREEN CAPTURE"
            setOnClickListener {
                val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(manager.createScreenCaptureIntent(), captureRequest)
            }
        }, match())
        root.addView(Button(this).apply {
            text = "STOP CAPTURE"
            setOnClickListener {
                stopService(Intent(this@MainActivity, LiveCaptureService::class.java))
                status.text = "Screen capture: OFF\nTile recognition: NOT VALIDATED\nAutomatic tapping: LOCKED"
            }
        }, match())
        root.addView(label("This build connects Android screen capture and accessibility. It will not tap tiles until the live image classifier is validated against real boards.", 13f, Color.LTGRAY))
        setContentView(root)
    }

    private fun match() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = 10
    }

    @Deprecated("Activity result API kept for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == captureRequest && resultCode == RESULT_OK && data != null) {
            val service = Intent(this, LiveCaptureService::class.java).apply {
                putExtra(LiveCaptureService.EXTRA_RESULT, resultCode)
                putExtra(LiveCaptureService.EXTRA_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service) else startService(service)
            status.text = "Screen capture: STARTED\nTile recognition: NOT VALIDATED\nAutomatic tapping: LOCKED"
        }
    }
}