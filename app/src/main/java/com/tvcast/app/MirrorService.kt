package com.tvcast.app

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import java.io.ByteArrayOutputStream

/** Captura a tela (MediaProjection) e publica quadros JPEG no MediaServer (/mirror). */
class MirrorService : Service() {
    companion object {
        @Volatile var running = false
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val EXTRA_QUALITY = "quality"
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, MirrorService::class.java)) }
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("mirror", "Espelhamento", NotificationManager.IMPORTANCE_LOW))
        val stopPi = PendingIntent.getService(this, 0,
            Intent(this, MirrorService::class.java).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "mirror")
            .setSmallIcon(android.R.drawable.ic_menu_slideshow)
            .setContentTitle("Espelhando a tela")
            .setContentText("Toque em Parar para encerrar")
            .addAction(Notification.Action.Builder(null, "Parar", stopPi).build())
            .setOngoing(true).build()
        startForeground(7, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)

        if (intent?.action == "STOP" || intent == null) { stopSelf(); return START_NOT_STICKY }
        val code = intent.getIntExtra(EXTRA_CODE, 0)
        val data = intent.getParcelableExtra<Intent>(EXTRA_DATA) ?: run { stopSelf(); return START_NOT_STICKY }
        val quality = intent.getIntExtra(EXTRA_QUALITY, 60)

        MediaServer.start(this)
        val mpm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mpm.getMediaProjection(code, data)
        thread = HandlerThread("mirror").also { it.start() }
        val h = Handler(thread!!.looper)
        projection!!.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, h)

        val dm = resources.displayMetrics
        val scale = 1280f / maxOf(dm.widthPixels, dm.heightPixels).coerceAtLeast(1)
        val w = (dm.widthPixels * minOf(1f, scale)).toInt() and 1.inv()
        val hgt = (dm.heightPixels * minOf(1f, scale)).toInt() and 1.inv()
        reader = ImageReader.newInstance(w, hgt, PixelFormat.RGBA_8888, 2)
        display = projection!!.createVirtualDisplay("tvcast", w, hgt, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, h)

        var lastTs = 0L
        reader!!.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastTs < 60 || MediaServer.mirrorClients == 0) return@setOnImageAvailableListener // ~15 fps, só se alguém assiste
                lastTs = now
                val p = img.planes[0]
                val rowPad = p.rowStride - p.pixelStride * w
                val bmp = Bitmap.createBitmap(w + rowPad / p.pixelStride, hgt, Bitmap.Config.ARGB_8888)
                bmp.copyPixelsFromBuffer(p.buffer)
                val bos = ByteArrayOutputStream(80_000)
                Bitmap.createBitmap(bmp, 0, 0, w, hgt).compress(Bitmap.CompressFormat.JPEG, quality, bos)
                MediaServer.pushFrame(bos.toByteArray())
                bmp.recycle()
            } finally { img.close() }
        }, h)
        running = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        runCatching { display?.release() }
        runCatching { reader?.close() }
        runCatching { projection?.stop() }
        thread?.quitSafely()
        super.onDestroy()
    }
}
