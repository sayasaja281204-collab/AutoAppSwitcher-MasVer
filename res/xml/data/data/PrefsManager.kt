package com.masver.autoappswitcher.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class PrefsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("auto_app_switcher", Context.MODE_PRIVATE)

    var duration1: Int
        get() = prefs.getInt("duration1", 15)
        set(v) = prefs.edit().putInt("duration1", v).apply()

    var duration2: Int
        get() = prefs.getInt("duration2", 10)
        set(v) = prefs.edit().putInt("duration2", v).apply()

    fun saveApps(apps: List<String>) {
        val arr = JSONArray().apply { apps.forEach { put(it) } }
        prefs.edit().putString("apps", arr.toString()).apply()
    }

    fun loadApps(): List<String> {
        val raw = prefs.getString("apps", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { arr.getString(it) }
        } catch (e: Exception) { emptyList() }
    }
}
