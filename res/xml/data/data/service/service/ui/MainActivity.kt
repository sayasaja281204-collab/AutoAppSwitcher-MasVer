package com.masver.autoappswitcher

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.masver.autoappswitcher.data.PrefsManager
import com.masver.autoappswitcher.databinding.ActivityMainBinding
import com.masver.autoappswitcher.service.AppSwitcherAccessibilityService
import com.masver.autoappswitcher.service.SwitcherService

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var prefs: PrefsManager

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        prefs = PrefsManager(this)

        setupUI()
        checkPermissions()
    }

    private fun setupUI() {
        // Owner badge
        b.tvOwner.text = "OWNER: MAS VER"

        // Durasi
        b.etDur1.setText(prefs.duration1.toString())
        b.etDur2.setText(prefs.duration2.toString())

        b.btnSaveDuration.setOnClickListener {
            val d1 = b.etDur1.text.toString().toIntOrNull() ?: 15
            val d2 = b.etDur2.text.toString().toIntOrNull() ?: 10
            if (d1 < 1 || d2 < 1) {
                Toast.makeText(this, "Durasi minimal 1 detik", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.duration1 = d1
            prefs.duration2 = d2
            Toast.makeText(this, "Durasi disimpan", Toast.LENGTH_SHORT).show()
            updateDashboard()
        }

        b.btnSelectApps.setOnClickListener {
            startActivity(Intent(this, AppSelectionActivity::class.java))
        }

        b.btnStart.setOnClickListener {
            if (!AppSwitcherAccessibilityService.isRunning()) {
                Toast.makeText(this, "Aktifkan Accessibility Service dulu!", Toast.LENGTH_LONG).show()
                openAccessibilitySettings()
                return@setOnClickListener
            }
            if (prefs.loadApps().isEmpty()) {
                Toast.makeText(this, "Pilih minimal 1 aplikasi", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            sendServiceAction(SwitcherService.ACTION_START)
        }

        b.btnPause.setOnClickListener { sendServiceAction(SwitcherService.ACTION_PAUSE) }
        b.btnResume.setOnClickListener { sendServiceAction(SwitcherService.ACTION_RESUME) }
        b.btnStop.setOnClickListener { sendServiceAction(SwitcherService.ACTION_STOP) }

        b.btnAccessibility.setOnClickListener { openAccessibilitySettings() }

        SwitcherService.onStateUpdate = { runOnUiThread { updateDashboard() } }
    }

    private fun sendServiceAction(action: String) {
        val i = Intent(this, SwitcherService::class.java).setAction(action)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i)
        else startService(i)
    }

    private fun updateDashboard() {
        b.tvCurrentApp.text = SwitcherService.currentApp
        b.tvNextApp.text = SwitcherService.nextApp
        b.tvRound.text = "PUTARAN ${SwitcherService.currentRound}"
        b.tvCountdown.text = "${SwitcherService.countdown}s"
        b.tvAppCount.text = "${prefs.loadApps().size} APP"
        b.tvStatus.text = when {
            SwitcherService.isPaused -> "PAUSED"
            SwitcherService.isRunning -> "RUNNING"
            else -> "IDLE"
        }
        // UI accessibility indicator
        b.tvAccStatus.text = if (AppSwitcherAccessibilityService.isRunning())
            "ACCESSIBILITY: ON" else "ACCESSIBILITY: OFF"
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun checkPermissions() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        updateDashboard()
    }

    override fun onDestroy() {
        super.onDestroy()
        SwitcherService.onStateUpdate = null
    }
}
