package com.swerai.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class SwerAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var lastScreenText: String = ""
            private set

        fun isEnabled(): Boolean = lastScreenText.isNotBlank()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            val root = rootInActiveWindow ?: return
            val builder = StringBuilder()
            collectText(root, builder)
            val text = builder.toString().replace(Regex("\\s+"), " ").trim()
            if (text.isNotBlank()) lastScreenText = text.take(4000)
        } catch (_: Exception) {
        }
    }

    private fun collectText(node: AccessibilityNodeInfo?, out: StringBuilder) {
        if (node == null) return
        val t = node.text?.toString()
        if (!t.isNullOrBlank()) out.append(t).append(' ')
        for (i in 0 until node.childCount) {
            collectText(node.getChild(i), out)
        }
    }

    override fun onInterrupt() {}
}