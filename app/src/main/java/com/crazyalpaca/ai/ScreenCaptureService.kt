
package com.crazyalpaca.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager

class ScreenCaptureService : Service() {

    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        const val ACTION_STOP =
            "com.crazyalpaca.ai.STOP_CAPTURE"

        private const val CHANNEL_ID = "alpaca_capture"
        private const val NOTIFICATION_ID = 1001

        data class FrameSnapshot(val bitmap: Bitmap, val sequence: Long)

        @Volatile
        private var latestFrame: Bitmap? = null
        private var latestFrameSequence: Long = 0L

        fun getLatestFrameSnapshot(): FrameSnapshot? {
            return synchronized(ScreenCaptureService::class.java) {
                val copy = latestFrame?.copy(Bitmap.Config.ARGB_8888, false) ?: return@synchronized null
                FrameSnapshot(copy, latestFrameSequence)
            }
        }

        fun getLatestFrame(): Bitmap? = getLatestFrameSnapshot()?.bitmap
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private val projectionCallback =
        object : MediaProjection.Callback() {
            override fun onStop() {
                stopCapture()
                stopSelf()
            }
        }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        captureThread = HandlerThread(
            "CrazyAlpacaCapture"
        ).apply {
            start()
        }

        captureHandler = Handler(
            captureThread!!.looper
        )
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(
            EXTRA_RESULT_CODE,
            0
        ) ?: 0

        val resultData: Intent? =
            if (Build.VERSION.SDK_INT >= 33) {
                intent?.getParcelableExtra(
                    EXTRA_RESULT_DATA,
                    Intent::class.java
                )
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra(
                    EXTRA_RESULT_DATA
                )
            }

        if (resultCode == 0 || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val notification = createNotification()

            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(
                    NOTIFICATION_ID,
                    notification
                )
            }

            startCapture(resultCode, resultData)

        } catch (e: Exception) {
            e.printStackTrace()
            stopCapture()
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun startCapture(
        resultCode: Int,
        resultData: Intent
    ) {

        if (mediaProjection != null) {
            return
        }

        val manager = getSystemService(
            Context.MEDIA_PROJECTION_SERVICE
        ) as MediaProjectionManager

        mediaProjection = manager.getMediaProjection(
            resultCode,
            resultData
        ) ?: throw IllegalStateException(
            "MediaProjection permission was not granted"
        )

        val metrics = getScreenMetrics()

        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi

        mediaProjection?.registerCallback(
            projectionCallback,
            captureHandler
        )

        imageReader = ImageReader.newInstance(
            width,
            height,
            PixelFormat.RGBA_8888,
            3
        )

        imageReader?.setOnImageAvailableListener(
            { reader ->

                val image = reader.acquireLatestImage()
                    ?: return@setOnImageAvailableListener

                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer

                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride

                    val paddedWidth =
                        rowStride / pixelStride

                    val paddedBitmap = Bitmap.createBitmap(
                        paddedWidth,
                        image.height,
                        Bitmap.Config.ARGB_8888
                    )

                    buffer.rewind()
                    paddedBitmap.copyPixelsFromBuffer(buffer)

                    val frame = Bitmap.createBitmap(
                        paddedBitmap,
                        0,
                        0,
                        image.width,
                        image.height
                    )

                    paddedBitmap.recycle()

                    synchronized(ScreenCaptureService::class.java) {
                        latestFrame?.recycle()
                        latestFrame = frame
                        // Monotonic frame IDs let automation reject stale images
                        // captured before the most recent accessibility gesture.
                        latestFrameSequence++
                    }

                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    image.close()
                }

            },
            captureHandler
        )

        virtualDisplay =
            mediaProjection?.createVirtualDisplay(
                "CrazyAlpacaScreen",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null,
                captureHandler
            )
    }

    private fun getScreenMetrics(): DisplayMetrics {
        val metrics = DisplayMetrics()

        if (Build.VERSION.SDK_INT >= 30) {
            val windowManager =
                getSystemService(WindowManager::class.java)

            val bounds = windowManager.currentWindowMetrics.bounds

            metrics.widthPixels = bounds.width()
            metrics.heightPixels = bounds.height()

            metrics.densityDpi =
                resources.displayMetrics.densityDpi
        } else {
            @Suppress("DEPRECATION")
            val windowManager =
                getSystemService(
                    Context.WINDOW_SERVICE
                ) as WindowManager

            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(
                metrics
            )
        }

        return metrics
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Crazy Alpaca Screen Capture",
                NotificationManager.IMPORTANCE_LOW
            )

            channel.description =
                "Keeps screen capture running"

            val manager = getSystemService(
                NotificationManager::class.java
            )

            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val builder =
            if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(this, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }

        return builder
            .setContentTitle("Crazy Alpaca AI")
            .setContentText("Screen capture is active")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
    }

    private fun stopCapture() {
        try {
            virtualDisplay?.release()
            virtualDisplay = null

            imageReader?.setOnImageAvailableListener(
                null,
                null
            )

            imageReader?.close()
            imageReader = null

            mediaProjection?.unregisterCallback(
                projectionCallback
            )

            mediaProjection?.stop()
            mediaProjection = null

            synchronized(ScreenCaptureService::class.java) {
                latestFrame?.recycle()
                latestFrame = null
            }

        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        stopCapture()

        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }
}
