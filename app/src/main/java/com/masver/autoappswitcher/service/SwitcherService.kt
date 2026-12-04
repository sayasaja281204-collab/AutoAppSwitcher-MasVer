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

                // --- LOGIKA BARU: MENUNGGU TULISAN PERSETUJUAN ---
                // Tunggu 5 detik pertama agar game mulai loading
                countdown = 5
                for (s in 5 downTo 1) {
                    if (!isRunning || isPaused) break
                    countdown = s
                    notifyUI()
                    delay(1000)
                }

                var isWaiting = true
                countdown = 0
                
                while (isActive && isRunning && isWaiting) {
                    if (isPaused) { delay(1000); continue }
                    
                    val screenText = AppSwitcherAccessibilityService.instance?.getScreenText() ?: ""
                    
                    // Kita cari tulisan persetujuan khas Moonton
                    if (screenText.contains("saya telah membaca") || 
                        screenText.contains("menyetujui") || 
                        screenText.contains("persetujuan dan kebijakan")) {
                        
                        // TULISAN DITEMUKAN! 
                        // Karena centangnya nyala otomatis barengan sama tulisan ini,
                        // kita kasih jeda 2 detik saja biar centangnya sempat nyala visualnya.
                        delay(2000) 
                        isWaiting = false // LANGSUNG PINDAH!
                    } else {
                        delay(500) // Cek tiap setengah detik
                    }
                    
                    // SAFETY TIMER: Kalau 60 detik ga nemu tulisan itu (misal buka WA), paksa pindah
                    countdown++
                    if (countdown > 120) { 
                        isWaiting = false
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
            .setContentText("▶ $currentApp | ⏭ Menunggu Persetujuan...")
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
