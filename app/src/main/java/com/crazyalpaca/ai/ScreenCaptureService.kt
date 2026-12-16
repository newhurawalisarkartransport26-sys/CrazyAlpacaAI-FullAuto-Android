package com.crazyalpaca.ai

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.media.projection.MediaProjectionManager

class ScreenCaptureService : Service() {

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        // Screen capture permission and MediaProjection
        // initialization will be connected next.

        stopSelf()
        return START_NOT_STICKY
    }
}
