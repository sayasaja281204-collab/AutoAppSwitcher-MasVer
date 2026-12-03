package com.masver.autoappswitcher

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.masver.autoappswitcher.adapter.AppListAdapter
import com.masver.autoappswitcher.data.AppInfo
import com.masver.autoappswitcher.data.PrefsManager
import com.masver.autoappswitcher.databinding.ActivityAppSelectionBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppSelectionActivity : AppCompatActivity() {

    private lateinit var b: ActivityAppSelectionBinding
    private lateinit var prefs: PrefsManager
    private lateinit var adapter: AppListAdapter
    private val selected = mutableListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityAppSelectionBinding.inflate(layoutInflater)
        setContentView(b.root)
        prefs = PrefsManager(this)
        selected.addAll(prefs.loadApps())

        adapter = AppListAdapter(
            selectedPackages = selected,
            onToggle = { pkg, isSelected ->
                if (isSelected) {
                    if (selected.size >= 10) {
                        Toast.makeText(this, "Maksimal 10 aplikasi!", Toast.LENGTH_SHORT).show()
                        false
                    } else {
                        selected.add(pkg); true
                    }
                } else {
                    selected.remove(pkg); true
                }
            }
        )

        b.rvApps.layoutManager = LinearLayoutManager(this)
        b.rvApps.adapter = adapter

        b.btnSave.setOnClickListener {
            if (selected.isEmpty()) {
                Toast.makeText(this, "Pilih minimal 1 aplikasi", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.saveApps(selected)
            Toast.makeText(this, "Tersimpan: ${selected.size} aplikasi", Toast.LENGTH_SHORT).show()
            finish()
        }

        loadApps()
    }

    private fun loadApps() {
        CoroutineScope(Dispatchers.IO).launch {
            val pm = packageManager
            val intent = android.content.Intent(android.content.Intent.ACTION_MAIN, null)
                .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            val resolveInfos = pm.queryIntentActivities(intent, 0)
            val list = resolveInfos.mapNotNull { ri ->
                try {
                    val ai = ri.activityInfo.applicationInfo
                    AppInfo(
                        packageName = ai.packageName,
                        appName = pm.getApplicationLabel(ai).toString(),
                        icon = ai.loadIcon(pm),
                        isSystemApp = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    )
                } catch (e: Exception) { null }
            }.distinctBy { it.packageName }
             .sortedBy { it.appName.lowercase() }

            withContext(Dispatchers.Main) {
                adapter.submitList(list)
            }
        }
    }
}
