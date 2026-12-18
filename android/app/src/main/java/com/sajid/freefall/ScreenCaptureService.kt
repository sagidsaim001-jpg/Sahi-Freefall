package com.sajid.freefall

import android.app.Activity
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import com.sajid.freefall.agent.Notifications
import com.sajid.freefall.core.FrameGate
import com.sajid.freefall.core.Metric
import java.io.ByteArrayOutputStream

/**
 * Screen sharing for as long as the user keeps it on, with a persistent notification.
 * Frames are scaled, rate-limited, privacy-filtered and kept in memory only. Gemini Live video input is limited to one JPEG frame per second.
 */
class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var pending: Image? = null
    private var padded: Bitmap? = null
    private var lastProcessedAt = 0L
    private var screenWidth = 0
    private val gate = FrameGate()
    private val grid = IntArray(GRID * GRID)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra(EXTRA_RESULT_DATA) as? Intent
        if (resultCode != Activity.RESULT_OK || data == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (projection != null) return START_NOT_STICKY

        try {
            val notification = Notifications.screen(this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(Notifications.SCREEN_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(Notifications.SCREEN_ID, notification)
            }
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val p = manager.getMediaProjection(resultCode, data) ?: error("Android did not grant screen capture.")
            projection = p
            thread = HandlerThread("jarvis-screen").also { it.start() }
            handler = Handler(thread!!.looper)
            p.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopSelf()
                }
            }, handler)
            val (width, height, dpi) = captureSize()
            screenWidth = metrics().widthPixels
            reader = newReader(width, height)
            display = p.createVirtualDisplay(
                "SAiM", width, height, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, handler,
            )
            JarvisApp.controller(this).onScreenSharing(this, true)
        } catch (e: Exception) {
            JarvisApp.controller(this).onScreenError(e.message ?: "Could not start screen sharing.")
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun metrics() = DisplayMetrics().also {
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(it)
    }

    private fun captureSize(): Triple<Int, Int, Int> {
        val settings = JarvisApp.controller(this).settings
        val longest = if (settings.lowMemory) 768 else if (settings.highQualityFrames) 1280 else 1024
        val m = metrics()
        val scale = minOf(1f, longest.toFloat() / maxOf(m.widthPixels, m.heightPixels))
        return Triple((m.widthPixels * scale).toInt() / 2 * 2, (m.heightPixels * scale).toInt() / 2 * 2, m.densityDpi)
    }

    private fun newReader(width: Int, height: Int) =
        ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3).apply {
            setOnImageAvailableListener({ r ->
                val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                pending?.close()
                pending = image
                schedule()
            }, handler)
        }

    private val process = Runnable { processPending() }

    /** Processes now or at the next allowed slot, so the final state of an animation is not lost. */
    private fun schedule() {
        val h = handler ?: return
        h.removeCallbacks(process)
        val interval = JarvisApp.controller(this).settings.frameIntervalMs
        h.postDelayed(process, (lastProcessedAt + interval - SystemClock.uptimeMillis()).coerceAtLeast(0))
    }

    private fun processPending() {
        val image = pending ?: return
        pending = null
        val started = SystemClock.uptimeMillis()
        lastProcessedAt = started
        try {
            val plane = image.planes[0]
            val rowWidth = plane.rowStride / plane.pixelStride
            var full = padded
            if (full == null || full.width != rowWidth || full.height != image.height) {
                full?.recycle()
                full = Bitmap.createBitmap(rowWidth, image.height, Bitmap.Config.ARGB_8888)
                padded = full
            }
            full.copyPixelsFromBuffer(plane.buffer)
            val frame = if (rowWidth == image.width) full else Bitmap.createBitmap(full, 0, 0, image.width, image.height)

            val small = Bitmap.createScaledBitmap(frame, GRID, GRID, true)
            small.getPixels(grid, 0, GRID, 0, 0, GRID, GRID)
            small.recycle()
            for (i in grid.indices) {
                val c = grid[i]
                grid[i] = (((c shr 16) and 255) * 3 + ((c shr 8) and 255) * 6 + (c and 255)) / 10
            }
            val changed = gate.shouldSend(grid)
            val controller = JarvisApp.controller(this)
            // The user explicitly enables screen sharing before this service starts.
            // Continuous mode sends a fresh JPEG at the configured cadence; diff mode saves data.
            if (changed || controller.settings.continuousScreen) {
                val out = ByteArrayOutputStream()
                frame.compress(Bitmap.CompressFormat.JPEG, if (controller.settings.highQualityFrames) 70 else 55, out)
                controller.onFrame(out.toByteArray())
                controller.metrics.record(Metric.FRAME, SystemClock.uptimeMillis() - started)
            }
            if (frame !== full) frame.recycle()
        } catch (e: Exception) {
            JarvisApp.controller(this).onScreenError("Screen frame failed: ${e.message}")
        } finally {
            image.close()
            resizeIfRotated()
        }
    }

    private fun resizeIfRotated() {
        val width = metrics().widthPixels
        if (width == screenWidth) return
        screenWidth = width
        val (w, h, dpi) = captureSize()
        val old = reader
        reader = newReader(w, h)
        display?.resize(w, h, dpi)
        display?.surface = reader!!.surface
        old?.close()
    }

    override fun onDestroy() {
        handler?.removeCallbacksAndMessages(null)
        // Release on the capture thread so an in-flight frame finishes first.
        val release = Runnable {
            pending?.close()
            pending = null
            display?.release()
            reader?.close()
            padded?.recycle()
            padded = null
            runCatching { projection?.stop() }
            projection = null
            thread?.quitSafely()
        }
        handler?.post(release) ?: release.run()
        JarvisApp.controller(this).onScreenSharing(this, false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.sajid.freefall.STOP_SCREEN"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val GRID = 32
    }
}
