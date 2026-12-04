package com.masver.autoappswitcher.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

class AppSwitcherAccessibilityService : AccessibilityService() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    
    var isReadyForScreenshot = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }
    override fun onInterrupt() { }

    override fun onDestroy() {
        super.onDestroy()
        mediaProjection?.stop()
        virtualDisplay?.release()
        imageReader?.close()
        instance = null
    }

    fun launchPackage(pkg: String): Boolean {
        return try {
            val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(intent)
            true
        } catch (e: Exception) { false }
    }

    // Inisialisasi tangkapan layar
    fun initScreenCapture(resultCode: Int, data: Intent) {
        val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = projectionManager.getMediaProjection(resultCode, data)
        
        val metrics = DisplayMetrics()
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            metrics.widthPixels = bounds.width()
            metrics.heightPixels = bounds.height()
            metrics.densityDpi = resources.displayMetrics.densityDpi
        } else {
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
        }

        imageReader = ImageReader.newInstance(metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 2)
        
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "ScreenCapture", metrics.widthPixels, metrics.heightPixels, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader?.surface, null, null
        )
        isReadyForScreenshot = true
    }

    // Fungsi pengecekan warna (Kuning / Centang Nyala)
    fun checkLoadingPixel(onResult: (Boolean) -> Unit) {
        if (!isReadyForScreenshot || imageReader == null) {
            onResult(false)
            return
        }

        Handler(Looper.getMainLooper()).postDelayed({
            val image = imageReader?.acquireLatestImage()
            if (image != null) {
                val planes = image.planes
                val buffer = planes[0].buffer
                val pixelStride = planes[0].pixelStride
                val rowStride = planes[0].rowStride
                val rowPadding = rowStride - pixelStride * image.width
                val bitmap = Bitmap.createBitmap(
                    image.width + rowPadding / pixelStride,
                    image.height, Bitmap.Config.ARGB_8888
                )
                bitmap.copyPixelsFromBuffer(buffer)
                image.close()

                // Area fokus (Y = 85% dari atas, artinya di bagian bawah tempat loading bar)
                val y = (bitmap.height * 0.85).toInt()
                
                // Kita cek 3 titik (Kiri, Tengah, Kanan) biar kalau garis kuning baru jalan dikit langsung ketahuan
                val xKiri = (bitmap.width * 0.2).toInt()   // 20% dari kiri
                val xTengah = bitmap.width / 2             // 50% (tengah)
                val xKanan = (bitmap.width * 0.8).toInt()  // 80% dari kiri

                val isYellowLeft = checkColor(bitmap.getPixel(xKiri, y))
                val isYellowCenter = checkColor(bitmap.getPixel(xTengah, y))
                val isYellowRight = checkColor(bitmap.getPixel(xKanan, y))

                // Jika salah satu titik ada yang berwarna kuning/terang, anggap TRUE
                onResult(isYellowLeft || isYellowCenter || isYellowRight)
            } else {
                onResult(false)
            }
        }, 100)
    }

    // Fungsi pendeteksi warna kuning / putih terang
    private fun checkColor(pixelColor: Int): Boolean {
        val r = (pixelColor shr 16) and 0xff
        val g = (pixelColor shr 8) and 0xff
        val b = pixelColor and 0xff

        // Warna kuning: Red & Green tinggi, Blue rendah
        val isYellow = r > 180 && g > 150 && b < 100
        // Warna putih/terang (centang nyala)
        val isBright = r > 220 && g > 220 && b > 220

        return isYellow || isBright
    }

    companion object {
        var instance: AppSwitcherAccessibilityService? = null
        fun isRunning(): Boolean = instance != null
    }
}
