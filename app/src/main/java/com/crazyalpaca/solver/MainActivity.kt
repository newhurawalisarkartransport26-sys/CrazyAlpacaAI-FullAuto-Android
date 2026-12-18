package com.crazyalpaca.solver

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
            setBackgroundColor(Color.rgb(17, 24, 39))
        }
        fun label(value: String, size: Float, color: Int) = TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 12)
        }
        root.addView(label("CRAZY ALPACA", 28f, Color.WHITE))
        root.addView(label("MATCH FIRST · BUILD 1", 16f, Color.rgb(120, 220, 170)))
        root.addView(label(
            "STRICT MODE\nOnly three confirmed identical selectable tiles.\nIf no confirmed triple exists: DO NOTHING.",
            17f, Color.WHITE
        ))
        root.addView(label(
            "Screen recognition and safe tapping are not enabled yet. This build establishes and tests the no-random-move rule.",
            14f, Color.LTGRAY
        ))
        setContentView(root)
    }
}
