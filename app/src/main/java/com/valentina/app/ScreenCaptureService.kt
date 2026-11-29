package com.valentina.app
import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.concurrent.thread

class ScreenCaptureService : Service() {
    companion object {
        @Volatile var latestFrameB64: String? = null
    }
    private var running = true
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val chId = "valentina_screen"
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(chId, "Valentina Pantalla", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        val notif = Notification.Builder(this, chId).setContentTitle("Valentina viendo pantalla").setSmallIcon(android.R.drawable.ic_menu_view).build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, notif, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notif)
        }
        val code = intent?.getIntExtra("code", Activity.RESULT_CANCELED) ?: return START_NOT_STICKY
        val data = intent.getParcelableExtra<Intent>("data") ?: return START_NOT_STICKY
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = mpm.getMediaProjection(code, data)
        projection.registerCallback(object : MediaProjection.Callback() {}, Handler(Looper.getMainLooper()))
        val reader = ImageReader.newInstance(720, 1280, PixelFormat.RGBA_8888, 2)
        projection.createVirtualDisplay("ValentinaScreen", 720, 1280, 320, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, null)
        thread {
            while (running) {
                Thread.sleep(1500)
                val img = reader.acquireLatestImage() ?: continue
                val plane = img.planes.first()
                val full = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, 1280, Bitmap.Config.ARGB_8888)
                full.copyPixelsFromBuffer(plane.buffer)
                img.close()
                val bmp = Bitmap.createBitmap(full, 0, 0, 720, 1280)
                val out = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 60, out)
                full.recycle()
                bmp.recycle()
                val jpeg = out.toByteArray()
                latestFrameB64 = "data:image/jpeg;base64," + Base64.encodeToString(jpeg, Base64.NO_WRAP)
                postFrame(jpeg)
            }
        }
        return START_STICKY
    }

    private fun postFrame(jpeg: ByteArray) {
        try {
            val c = java.net.URL("http://127.0.0.1:12393/screen-frame").openConnection() as java.net.HttpURLConnection
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 1000
            c.readTimeout = 1000
            c.setRequestProperty("Content-Type", "image/jpeg")
            c.outputStream.use { it.write(jpeg) }
            c.responseCode
            c.disconnect()
        } catch (e: Exception) { }
    }

    override fun onDestroy() { running = false; latestFrameB64 = null; super.onDestroy() }
}
