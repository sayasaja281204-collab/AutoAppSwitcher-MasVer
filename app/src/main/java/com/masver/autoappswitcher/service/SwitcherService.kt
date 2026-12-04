package com.masver.autoappswitcher.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.masver.autoappswitcher.MainActivity
import com.masver.autoappswitcher.R
import com.masver.autoappswitcher.data.PrefsManager
import kotlinx.coroutines.*

class SwitcherService : Service() {

    companion object {
        const val CHANNEL_ID = "switcher_channel"
        const val NOTIF_ID = 1001

        const val ACTION_START = "com.masver.START"
        const val ACTION_PAUSE = "com.masver.PAUSE"
        const val ACTION_RESUME = "com.masver.RESUME"
        const val ACTION_STOP = "com.masver.STOP"
        const val ACTION_NEXT = "com.masver.NEXT"

        var isRunning = false
        var isPaused = false
        var currentApp: String = "-"
        var nextApp: String = "-"
        var currentRound: Int = 1
        var countdown: Int = 0
        var totalApps: Int = 0

        var onStateUpdate: (() -> Unit)? = null
    }

    private lateinit var prefs: PrefsManager
    private var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var tvOverlayCountdown: TextView? = null
    private var btnOverlayPause: TextView? = null
    private var skipCurrentApp = false

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsManager(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startSwitching()
            ACTION_PAUSE -> { isPaused = true; job?.cancel(); updateOverlay(); updateNotif(); notifyUI() }
            ACTION_RESUME -> if (isRunning && isPaused) { isPaused = false; startSwitching(resume = true) }
            ACTION_STOP -> stopSwitching()
            ACTION_NEXT -> { skipCurrentApp = true; updateOverlay() }
        }
        return START_STICKY
    }

    private fun startSwitching(resume: Boolean = false) {
        val apps = prefs.loadApps()
        if (apps.isEmpty()) { stopSelf(); return }

        if (!resume) {
            isRunning = true
            isPaused = false
            currentRound = 1
            totalApps = apps.size
            showOverlay() // Memunculkan tombol melayang pertama kali
        } else {
            isRunning = true
        }

        startForeground(NOTIF_ID, buildNotification())

        job?.cancel()
        job = scope.launch {
            var appIndex = 0
            while (isActive && isRunning) {
                val appsList = prefs.loadApps()
                if (appsList.isEmpty()) break

                if (appIndex >= appsList.size) {
                    appIndex = 0
                    currentRound = if (currentRound == 1) 2 else 1
                }

                val duration = if (currentRound == 1) prefs.duration1 else prefs.duration2
                val pkg = appsList[appIndex]
                val nextIdx = (appIndex + 1) % appsList.size

                currentApp = getAppName(pkg)
                nextApp = getAppName(appsList[nextIdx])
                skipCurrentApp = false

                withContext(Dispatchers.Main) {
                    // BUKA APLIKASI TUJUAN
                    AppSwitcherAccessibilityService.instance?.launchPackage(pkg)
                        ?: launchFallback(pkg)
                    
                    // PASTIKAN TOMBOL MELAYANG MUNCUL SAAT PINDAH APLIKASI
                    if (overlayView == null) {
                        showOverlay()
                    }
                }

                countdown = duration
                for (s in duration downTo 1) {
                    if (!isRunning || isPaused || skipCurrentApp) break
                    countdown = s
                    withContext(Dispatchers.Main) { updateOverlay() }
                    updateNotif()
                    notifyUI()
                    delay(1000)
                }

                appIndex++
                notifyUI()
            }
        }
    }

    private fun showOverlay() {
        if (overlayView != null) return

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val inflater = getSystemService(Context.LAYOUT_INFLATER_SERVICE) as LayoutInflater
        overlayView = inflater.inflate(R.layout.layout_overlay, null)

        tvOverlayCountdown = overlayView?.findViewById(R.id.tvOverlayCountdown)
        btnOverlayPause = overlayView?.findViewById(R.id.btnOverlayPause)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        params.x = 20
        params.y = 0

        overlayView?.findViewById<TextView>(R.id.btnOverlayPause)?.setOnClickListener {
            if (isPaused) {
                startService(Intent(this, SwitcherService::class.java).setAction(ACTION_RESUME))
            } else {
                startService(Intent(this, SwitcherService::class.java).setAction(ACTION_PAUSE))
            }
        }

        overlayView?.findViewById<TextView>(R.id.btnOverlayNext)?.setOnClickListener {
            startService(Intent(this, SwitcherService::class.java).setAction(ACTION_NEXT))
        }

        overlayView?.findViewById<TextView>(R.id.btnOverlayStop)?.setOnClickListener {
            startService(Intent(this, SwitcherService::class.java).setAction(ACTION_STOP))
        }

        try {
            windowManager?.addView(overlayView, params)
        } catch (e: Exception) { 
            // Gagal menampilkan, biasanya karena izin overlay belum diberikan
        }
    }

    private fun updateOverlay() {
        tvOverlayCountdown?.text = countdown.toString()
        btnOverlayPause?.text = if (isPaused) "▶" else "II"
    }

    private fun removeOverlay() {
        if (overlayView != null) {
            try { windowManager?.removeView(overlayView) } catch (e: Exception) {}
            overlayView = null
        }
    }

    private fun launchFallback(pkg: String) {
        try {
            val i = packageManager.getLaunchIntentForPackage(pkg)
            i?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            i?.let { startActivity(it) }
        } catch (_: Exception) {}
    }

    private fun getAppName(pkg: String): String {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (e: Exception) { pkg }
    }

    private fun stopSwitching() {
        isRunning = false
        isPaused = false
        countdown = 0
        job?.cancel()
        removeOverlay()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        notifyUI()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val chan = NotificationChannel(CHANNEL_ID, "Auto App Switcher", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(chan)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stopIntent = PendingIntent.getService(this, 1, Intent(this, SwitcherService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val pauseIntent = PendingIntent.getService(this, 2, Intent(this, SwitcherService::class.java).setAction(if (isPaused) ACTION_RESUME else ACTION_PAUSE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Auto App Switcher • Putaran $currentRound")
            .setContentText("▶ $currentApp | ⏭ $nextApp | ⏱ ${countdown}s")
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, if (isPaused) "RESUME" else "PAUSE", pauseIntent)
            .addAction(0, "STOP", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotif() {
        try { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification()) } catch (_: Exception) {}
    }

    private fun notifyUI() { onStateUpdate?.invoke() }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        job?.cancel()
        scope.cancel()
        removeOverlay()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
