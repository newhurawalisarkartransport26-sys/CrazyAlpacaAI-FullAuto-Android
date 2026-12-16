
package com.crazyalpaca.ai

import android.app.Activity
import android.os.Bundle
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import android.view.Gravity

class MainActivity : Activity() {

    private lateinit var status: TextView

    private val captureLauncher =
        registerForActivityResult(
            android.app.ActivityResultContracts
                .StartActivityForResult()
        ) { result ->

            if (result.resultCode == RESULT_OK) {
                status.text = "Screen permission granted"
            } else {
                status.text = "Screen permission denied"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
        }

        status = TextView(this).apply {
            text = "AI ENGINE READY"
            textSize = 18f
            setTextColor(Color.GREEN)
            setPadding(10, 35, 10, 35)
        }

        val capture = Button(this).apply {
            text = "ENABLE SCREEN CAPTURE"
            setOnClickListener {
                val manager =
                    getSystemService(
                        Context.MEDIA_PROJECTION_SERVICE
                    ) as MediaProjectionManager

                captureLauncher.launch(
                    manager.createScreenCaptureIntent()
                )
            }
        }

        root.addView(title)
        root.addView(status)
        root.addView(capture)

        setContentView(root)
    }
}
