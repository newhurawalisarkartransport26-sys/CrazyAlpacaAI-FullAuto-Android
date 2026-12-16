
package com.crazyalpaca.ai

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var startButton: Button
    private var running = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 35, 28, 35)
            setBackgroundColor(Color.rgb(15, 20, 35))
        }

        val title = TextView(this).apply {
            text = "CRAZY ALPACA AI"
            textSize = 28f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        status = TextView(this).apply {
            text = "AI ENGINE: READY"
            textSize = 18f
            setTextColor(Color.GREEN)
            gravity = Gravity.CENTER
            setPadding(10, 35, 10, 35)
        }

        startButton = Button(this).apply {
            text = "START AI"
            textSize = 20f
            setOnClickListener {
                running = !running
                text = if (running) "STOP AI" else "START AI"
                status.text = if (running) {
                    "AI STARTED - ENGINE DEMO"
                } else {
                    "AI ENGINE: READY"
                }
            }
        }

        val info = TextView(this).apply {
            text = "Board recognition and gameplay automation will be added in upcoming modules."
            textSize = 15f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(10, 30, 10, 10)
        }

        root.addView(title)
        root.addView(status)
        root.addView(startButton)
        root.addView(info)

        setContentView(root)
    }
}
