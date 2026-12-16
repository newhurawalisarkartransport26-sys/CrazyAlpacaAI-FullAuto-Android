
package com.crazyalpaca.ai

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper

class GameScanner(
    private val controller: GameController,
    private val config: GameConfig
) {

    interface ScanListener {
        fun onScreenCaptured(bitmap: Bitmap)
        fun onScanError(message: String)
    }

    private val handler = Handler(
        Looper.getMainLooper()
    )

    private var scanning = false
    private var listener: ScanListener? = null

    private val scanRunnable = object : Runnable {

        override fun run() {

            if (!scanning) return

            try {
                val screenshot =
                    controller.captureCurrentScreen()

                if (screenshot != null) {
                    listener?.onScreenCaptured(
                        screenshot
                    )
                } else {
                    listener?.onScanError(
                        "Screen capture unavailable"
                    )
                }

            } catch (e: Exception) {
                listener?.onScanError(
                    e.message ?: "Unknown scanning error"
                )
            }

            if (scanning) {
                handler.postDelayed(
                    this,
                    config.scanIntervalMs
                )
            }
        }
    }

    fun setListener(
        scanListener: ScanListener
    ) {
        listener = scanListener
    }

    fun start() {
        if (scanning || !config.isValid()) return

        scanning = true
        controller.start()

        handler.post(scanRunnable)
    }

    fun stop() {
        scanning = false
        handler.removeCallbacks(scanRunnable)
        controller.stop()
    }

    fun isScanning(): Boolean {
        return scanning
    }
}
