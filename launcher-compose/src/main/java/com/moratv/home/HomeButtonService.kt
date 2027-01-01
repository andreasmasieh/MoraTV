package com.moratv.home

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Makes the remote's Home button open MoraTV (after Veil's HomeButtonService). It only looks at
 * the Home key and at which app's window comes to the front; it never reads screen content.
 */
class HomeButtonService : AccessibilityService() {
    override fun onServiceConnected() {
        Log.i("MoraTVHomeKey", "connected")
    }

    override fun onKeyEvent(e: KeyEvent): Boolean {
        Log.i("MoraTVHomeKey", "key ${e.keyCode} action ${e.action}")
        if (e.keyCode != KeyEvent.KEYCODE_HOME) return false
        if (e.action == KeyEvent.ACTION_UP && !e.isCanceled) goHome()
        return true
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val p = e.packageName
        val c = e.className
        if (p == null || c == null) return
        val pkg = p.toString()
        val cls = c.toString()
        Log.i("MoraTVHomeKey", "window $pkg / $cls")
        // Only the stock home *screen* itself, not its other screens.
        if ((pkg == "com.google.android.tvlauncher" && cls.endsWith("MainActivity")) ||
            (pkg == "com.google.android.apps.tv.launcherx" && cls.endsWith("HomeActivity"))
        ) {
            goHome()
        }
    }

    override fun onInterrupt() {}

    private fun goHome() {
        try {
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
            )
        } catch (_: Throwable) {
            // never crash; the stock home stays as a fallback
        }
    }
}
