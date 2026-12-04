package com.masver.autoappswitcher.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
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

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsManager(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startSwitching()
            ACTION_PAUSE -> { isPaused = true; job?.cancel(); updateNotif(); notifyUI() }
            ACTION_RESUME -> if (isRunning && isPaused) { isPaused = false; startSwitching(resume = true) }
            ACTION_STOP -> stopSwitching()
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

                val pkg = appsList[appIndex]
                val nextIdx = (appIndex + 1) % appsList.size

                currentApp = getAppName(pkg)
                nextApp = getAppName(appsList[nextIdx])

                withContext(Dispatchers.Main) {
                    AppSwitcherAccessibilityService.instance?.launchPackage(pkg)
                        ?: launchFallback(pkg)
                }

                // --- LOGIKA DETEKSI WARNA KUNING / CENTANG ---
                delay(4000) // Tunggu 4 detik agar layar loading game terbuka penuh
                
                var isSwitching = true
                countdown = 0
                var colorFoundCount = 0

                while (isActive && isRunning && isSwitching) {
                    if (isPaused) { delay(1000); continue }
                    
                    var foundColor = false
                    withContext(Dispatchers.Main) {
                        AppSwitcherAccessibilityService.instance?.checkLoadingPixel { result ->
                            foundColor = result
                        }
                    }
                    
                    delay(500) // Jeda 0.5 detik untuk screenshot

                    if (foundColor) {
                        colorFoundCount++
                        // Jika terdeteksi kuning/terang 2 kali berturut-turut (1 detik), PINDAH!
                        if (colorFoundCount >= 2) {
                            isSwitching = false
                        }
                    } else {
                        colorFoundCount = 0
                    }
                    
                    // Safety timer (maksimal 60 detik)
                    countdown++
                    if (countdown > 120) {
                        isSwitching = false
                    }
                    
                    updateNotif()
                    notifyUI()
                }

                appIndex++
                notifyUI()
            }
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
            .setContentText("▶ $currentApp | ⏭ Menunggu Loading Kuning...")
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
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
