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

    // Fungsi untuk mengecek apakah ada CheckBox (centang) yang sedang NYALA
    fun isAnyCheckboxChecked(): Boolean {
        val root = rootInActiveWindow ?: return false
        return findCheckedBox(root)
    }

    private fun findCheckedBox(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        
        // Cek apakah node ini adalah CheckBox atau memiliki status Checked
        if (node.className == "android.widget.CheckBox" || node.isCheckable) {
            if (node.isChecked) {
                return true // Ketemu centang yang nyala!
            }
        }
        
        // Cek ke anak-anaknya (recursive)
        for (i in 0 until node.childCount) {
            if (findCheckedBox(node.getChild(i))) {
                return true
            }
        }
        return false
    }

    companion object {
        var instance: AppSwitcherAccessibilityService? = null
        fun isRunning(): Boolean = instance != null
    }
}
