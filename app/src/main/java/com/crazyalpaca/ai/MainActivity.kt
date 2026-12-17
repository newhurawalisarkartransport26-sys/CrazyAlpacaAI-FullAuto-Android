package com.crazyalpaca.ai

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var scanSummary: TextView
    private lateinit var speedButton: Button
    private lateinit var strategyButton: Button
    private lateinit var traySlots: List<TextView>
    private lateinit var scanner: GameScanner
    private var trayCount = 0

    companion object {
        private const val REQUEST_CAPTURE = 100
        const val EXTRA_REQUEST_CAPTURE = "request_capture_from_overlay"
        @Volatile private var sharedScanner: GameScanner? = null

        fun getSharedScanner(): GameScanner {
            return sharedScanner ?: synchronized(this) {
                sharedScanner ?: GameScanner(GameController(), GameConfig()).also { sharedScanner = it }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scanner = getSharedScanner()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(24))
            background = rounded(Color.rgb(13, 25, 25), 0, 0)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        scroll.addView(content)

        val brand = TextView(this).apply {
            text = "CRAZY ALPACA"
            textSize = 25f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            letterSpacing = .08f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "MATCH-3  •  LIVE BOARD SOLVER"
            textSize = 11f
            letterSpacing = .16f
            setTextColor(Color.rgb(151, 202, 169))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(18))
        }
        content.addView(brand)
        content.addView(subtitle)

        val statusCard = panel()
        val statusCaption = smallLabel("SOLVER STATUS")
        status = TextView(this).apply {
            text = "READY TO SCAN"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(148, 224, 166))
            setPadding(0, dp(7), 0, 0)
        }
        statusCard.addView(statusCaption)
        statusCard.addView(status)
        content.addView(statusCard, fullWidth())

        val boardCard = panel()
        boardCard.addView(sectionTitle("LIVE BOARD"))
        scanSummary = TextView(this).apply {
            text = "Waiting for screen capture. Scan the game to detect exposed tiles."
            textSize = 13f
            setTextColor(Color.rgb(190, 207, 199))
            setPadding(0, dp(7), 0, 0)
        }
        boardCard.addView(scanSummary)
        content.addView(boardCard, fullWidth())

        val trayCard = panel()
        trayCard.addView(sectionTitle("SEVEN-SLOT MATCH TRAY"))
        val trayRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(7))
        }
        val slots = ArrayList<TextView>()
        repeat(7) { index ->
            val slot = TextView(this).apply {
                text = "＋"
                textSize = 19f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(151, 183, 168))
                background = rounded(Color.rgb(31, 52, 47), Color.rgb(66, 94, 78), 1)
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                }
            }
            slots.add(slot)
            trayRow.addView(slot)
        }
        traySlots = slots
        trayCard.addView(trayRow)
        trayCard.addView(TextView(this).apply {
            text = "Three identical tiles clear automatically • Never guess an unreadable slot"
            textSize = 11f
            setTextColor(Color.rgb(155, 180, 168))
        })
        content.addView(trayCard, fullWidth())

        val stop = actionButton("■   STOP AUTO PLAY", Color.rgb(166, 48, 48))
        stop.setOnClickListener {
            scanner.stop()
            setStatus("STOPPED • AUTO TAP DISABLED", true)
        }
        content.addView(stop, fullWidth())

        val capture = actionButton("1  •  ENABLE SCREEN CAPTURE", Color.rgb(48, 91, 72))
        capture.setOnClickListener { requestScreenCapture() }
        content.addView(capture, fullWidth())

        val accessibility = actionButton("2  •  ENABLE ACCESSIBILITY", Color.rgb(48, 91, 72))
        accessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            setStatus("Enable Crazy Alpaca AI in Accessibility settings", false)
        }
        content.addView(accessibility, fullWidth())

        val scan = actionButton("SCAN ONLY  •  NO TAPS", Color.rgb(44, 88, 111))
        scan.setOnClickListener {
            if (ScreenCaptureService.getLatestFrame() == null) {
                setStatus("ENABLE SCREEN CAPTURE FIRST", false)
                requestScreenCapture()
            } else {
                scanner.start(false)
                setStatus("SCANNING • AUTO TAP OFF", true)
            }
        }
        content.addView(scan, fullWidth())

        val auto = actionButton("3  •  START FULL AUTO", Color.rgb(132, 103, 43))
        auto.setOnClickListener {
            if (ScreenCaptureService.getLatestFrame() == null) {
                setStatus("ENABLE SCREEN CAPTURE FIRST", false)
                requestScreenCapture()
            } else if (AlpacaAccessibilityService.instance == null) {
                setStatus("ENABLE ACCESSIBILITY FIRST", false)
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } else {
                scanner.start(true)
                setStatus("AUTO PLAY RUNNING • WATCH THE GAME", true)
            }
        }
        content.addView(auto, fullWidth())

        strategyButton = actionButton("SEARCH STRATEGY  •  PAIR FIRST", Color.rgb(55, 78, 68))
        strategyButton.setOnClickListener {
            strategyButton.text = "SEARCH STRATEGY  •  " + scanner.cycleSearchStrategy()
        }
        content.addView(strategyButton, fullWidth())

        speedButton = actionButton("SPEED  •  NORMAL 1X", Color.rgb(55, 68, 67))
        speedButton.setOnClickListener {
            val label = scanner.cycleSpeed()
            speedButton.text = "SPEED  •  $label"
        }
        content.addView(speedButton, fullWidth())

        content.addView(TextView(this).apply {
            text = "NB-style backtracking • reversible triple clearing • strategy ordering • 7-slot safety • rescan after every tap"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(133, 164, 151))
            setPadding(dp(8), dp(16), dp(8), dp(8))
        }, fullWidth())

        root.addView(scroll)
        setContentView(root)

        scanner.setListener(object : GameScanner.ScanListener {
            override fun onScreenCaptured(bitmap: android.graphics.Bitmap) {
                scanSummary.text = "Screen connected • ${bitmap.width} × ${bitmap.height} px"
            }
            override fun onScanError(message: String) {
                setStatus(message, false)
            }
            override fun onAutoMove(message: String) {
                setStatus(message, !message.contains("NO SAFE", true) &&
                    !message.contains("FAILED", true) && !message.contains("UNREADABLE", true))
                val detected = Regex("recognised (\\d+)", RegexOption.IGNORE_CASE).find(message)
                if (detected != null) scanSummary.text = "Exposed tiles recognised: ${detected.groupValues[1]}"
                val tray = Regex("tray (\\d+)/7", RegexOption.IGNORE_CASE).find(message)
                if (tray != null) updateTray(tray.groupValues[1].toInt())
            }
        })

        if (intent.getBooleanExtra(EXTRA_REQUEST_CAPTURE, false)) {
            window.decorView.post {
                setStatus("ALLOW SCREEN CAPTURE TO CONTINUE", false)
                requestScreenCapture()
            }
        }
    }

    private fun updateTray(count: Int) {
        trayCount = count.coerceIn(0, 7)
        traySlots.forEachIndexed { index, view ->
            val filled = index < trayCount
            view.text = if (filled) "●" else "＋"
            view.setTextColor(if (filled) Color.rgb(255, 216, 126) else Color.rgb(151, 183, 168))
            view.background = rounded(
                if (filled) Color.rgb(78, 65, 38) else Color.rgb(31, 52, 47),
                if (filled) Color.rgb(175, 135, 62) else Color.rgb(66, 94, 78), 1
            )
        }
    }

    private fun setStatus(message: String, good: Boolean) {
        status.text = message
        status.setTextColor(if (good) Color.rgb(148, 224, 166) else Color.rgb(255, 176, 130))
    }

    private fun panel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(14), dp(15), dp(14))
        background = rounded(Color.rgb(24, 42, 39), Color.rgb(48, 73, 63), 1)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(11) }
    }

    private fun sectionTitle(value: String) = smallLabel(value).apply {
        textSize = 12f
        setTextColor(Color.rgb(189, 218, 195))
    }

    private fun smallLabel(value: String) = TextView(this).apply {
        text = value
        textSize = 10f
        letterSpacing = .12f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.rgb(135, 173, 153))
    }

    private fun actionButton(label: String, color: Int) = Button(this).apply {
        text = label
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = rounded(color, color, 0)
        minHeight = dp(52)
        stateListAnimator = null
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(54)
        ).apply { bottomMargin = dp(8) }
    }

    private fun rounded(fill: Int, stroke: Int, strokeWidth: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(14).toFloat()
            if (strokeWidth > 0) setStroke(dp(strokeWidth), stroke)
        }

    private fun fullWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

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
                setStatus("SCREEN CAPTURE STARTING • RETURN TO GAME", true)
            } catch (e: Exception) {
                setStatus("CAPTURE ERROR: " + (e.message ?: "unknown"), false)
            }
        } else setStatus("SCREEN CAPTURE DENIED • TAP ENABLE AGAIN", false)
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
