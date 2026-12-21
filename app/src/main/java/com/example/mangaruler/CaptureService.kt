package com.example.mangaruler

import android.app.*
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.provider.MediaStore
import android.content.pm.ServiceInfo
import android.widget.Toast
import java.io.OutputStream

class CaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null

    private var saved = false
    private var attempts = 0

    companion object {
        private const val CHANNEL = "manga_capture"
        private const val NOTIFICATION_ID = 78
    }

    private val projectionCallback =
        object : MediaProjection.Callback() {
            override fun onStop() {
                cleanup()
                showRuler()
                stopSelf()
            }
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        if (projection != null) return START_NOT_STICKY

        val resultCode = intent?.getIntExtra(
            CaptureActivity.EXTRA_RESULT_CODE,
            Activity.RESULT_CANCELED
        ) ?: Activity.RESULT_CANCELED

        @Suppress("DEPRECATION")
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(
                CaptureActivity.EXTRA_DATA,
                Intent::class.java
            )
        } else {
            intent?.getParcelableExtra(
                CaptureActivity.EXTRA_DATA
            )
        }

        if (resultCode != Activity.RESULT_OK || data == null) {
            showRuler()
            stopSelf()
            return START_NOT_STICKY
        }

        createNotificationChannel()

        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Manga Ruler")
            .setContentText("جارٍ التقاط الشاشة...")
            .setOngoing(true)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }

            val manager = getSystemService(
                MEDIA_PROJECTION_SERVICE
            ) as MediaProjectionManager

            projection = manager.getMediaProjection(resultCode, data)

            if (projection == null) {
                finishCapture("تعذر بدء التقاط الشاشة")
                return START_NOT_STICKY
            }

            handlerThread = HandlerThread("MangaCaptureThread")
            handlerThread?.start()
            handler = Handler(handlerThread!!.looper)

            projection?.registerCallback(
                projectionCallback,
                handler
            )

            startCapture()

        } catch (e: Exception) {
            finishCapture("فشل التصوير: ${e.message}")
        }

        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL,
                "Manga Ruler Capture",
                NotificationManager.IMPORTANCE_LOW
            )

            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun startCapture() {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi

        imageReader = ImageReader.newInstance(
            width,
            height,
            android.graphics.PixelFormat.RGBA_8888,
            3
        )

        imageReader?.setOnImageAvailableListener(
            { reader ->
                if (saved) return@setOnImageAvailableListener

                var image: Image? = null

                try {
                    image = reader.acquireLatestImage()

                    if (image != null) {
                        saveImage(image)
                    } else {
                        retryCapture()
                    }

                } catch (e: Exception) {
                    finishCapture("تعذر حفظ الصورة: ${e.message}")
                } finally {
                    image?.close()
                }
            },
            handler
        )

        virtualDisplay = projection?.createVirtualDisplay(
            "MangaRulerCapture",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            handler
        )

        if (virtualDisplay == null) {
            finishCapture("تعذر إنشاء شاشة التصوير")
            return
        }

        handler?.postDelayed({
            retryCapture()
        }, 700)
    }

    private fun retryCapture() {
        if (saved) return

        attempts++

        if (attempts > 10) {
            finishCapture("لم تصل صورة الشاشة. حاول مرة أخرى.")
            return
        }

        handler?.postDelayed({
            if (!saved) {
                val image = try {
                    imageReader?.acquireLatestImage()
                } catch (_: Exception) {
                    null
                }

                if (image != null) {
                    try {
                        saveImage(image)
                    } catch (e: Exception) {
                        finishCapture("تعذر حفظ الصورة: ${e.message}")
                    } finally {
                        image.close()
                    }
                } else {
                    retryCapture()
                }
            }
        }, 300)
    }

    private fun saveImage(image: Image) {
        if (saved) return

        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width

        val paddedWidth =
            image.width + rowPadding / pixelStride

        val fullBitmap = Bitmap.createBitmap(
            paddedWidth,
            image.height,
            Bitmap.Config.ARGB_8888
        )

        buffer.rewind()
        fullBitmap.copyPixelsFromBuffer(buffer)

        val bitmap = Bitmap.createBitmap(
            fullBitmap,
            0,
            0,
            image.width,
            image.height
        )

        fullBitmap.recycle()

        val uri = saveToGallery(bitmap)
        bitmap.recycle()

        if (uri != null) {
            saved = true
            finishCapture("تم حفظ الصورة بنجاح")
        } else {
            finishCapture("تعذر حفظ الصورة في المعرض")
        }
    }

    private fun saveToGallery(bitmap: Bitmap): Uri? {
        if (Build.VERSION.SDK_INT < 29) {
            return null
        }

        val filename =
            "MangaRuler_${System.currentTimeMillis()}.png"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "Pictures/MangaRuler"
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val resolver = contentResolver
        var uri: Uri? = null

        try {
            uri = resolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ) ?: return null

            val output: OutputStream =
                resolver.openOutputStream(uri) ?: return null

            output.use {
                bitmap.compress(
                    Bitmap.CompressFormat.PNG,
                    100,
                    it
                )
            }

            val completed = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }

            resolver.update(uri, completed, null, null)

            return uri

        } catch (e: Exception) {
            uri?.let {
                try {
                    resolver.delete(it, null, null)
                } catch (_: Exception) {
                }
            }
            return null
        }
    }

    private fun finishCapture(message: String) {
        Toast.makeText(
            applicationContext,
            message,
            Toast.LENGTH_LONG
        ).show()

        cleanup()
        showRuler()

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun showRuler() {
        try {
            val intent = Intent(
                this,
                RulerService::class.java
            ).setAction(RulerService.SHOW_ALL)

            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (_: Exception) {
        }
    }

    private fun cleanup() {
        try {
            virtualDisplay?.release()
            virtualDisplay = null

            imageReader?.close()
            imageReader = null

            projection?.unregisterCallback(projectionCallback)
            projection?.stop()
            projection = null

            handlerThread?.quitSafely()
            handlerThread = null
            handler = null

        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }
}

