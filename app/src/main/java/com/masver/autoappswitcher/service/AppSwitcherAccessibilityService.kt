package com.masver.autoappswitcher.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AppSwitcherAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }
    override fun onInterrupt() { }

    override fun onDestroy() {
        super.onDestroy()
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

    // Fungsi untuk mengambil semua teks di layar (dibikin huruf kecil semua biar gampang dicari)
    fun getScreenText(): String {
        val root = rootInActiveWindow ?: return ""
        val stringBuilder = StringBuilder()
        findTextInNode(root, stringBuilder)
        return stringBuilder.toString().lowercase()
    }

    private fun findTextInNode(node: AccessibilityNodeInfo?, sb: StringBuilder) {
        if (node == null) return
        if (node.text != null) {
            sb.append(node.text.toString()).append(" ")
        }
        for (i in 0 until node.childCount) {
            findTextInNode(node.getChild(i), sb)
        }
    }

    companion object {
        var instance: AppSwitcherAccessibilityService? = null
        fun isRunning(): Boolean = instance != null
    }
}
