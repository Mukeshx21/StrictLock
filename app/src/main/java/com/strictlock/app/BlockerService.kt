package com.strictlock.app

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.PowerManager
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView

class BlockerService : AccessibilityService() {

    companion object {
        var connected = false
            private set
        var redirects = 0
            private set
    }

    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { Prefs(this) }

    private var allowed = emptySet<String>()      // essentials, usable even when locked
    private var ignore = emptySet<String>()       // overlays/dialogs that don't change the foreground app
    private var overlay: TextView? = null
    private val dismiss = Runnable { hideOverlay() }
    // Check the active window during a session even if a window event was missed.
    private val checkWindow = object : Runnable {
        override fun run() {
            handler.removeCallbacks(this)
            val left = prefs.remainingMs
            if (left == 0L || getSystemService(PowerManager::class.java)?.isInteractive != true) {
                hideOverlay()
                return
            }
            rootInActiveWindow?.packageName?.toString()?.let { onForeground(it) }
            handler.postDelayed(this, left.coerceAtMost(250L))
        }
    }
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "end") handler.post(checkWindow)
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) {
                handler.removeCallbacks(checkWindow)
                hideOverlay()
            } else {
                buildSets()
                checkWindow.run()
            }
        }
    }

    override fun onServiceConnected() {
        buildSets()
        val f = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_USER_PRESENT) }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, f)
        }
        prefs.sp.registerOnSharedPreferenceChangeListener(changes)
        connected = true
        checkWindow.run()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (prefs.remainingMs == 0L) return
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            e.packageName?.toString()?.let { onForeground(it) }
        } else if (e.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            rootInActiveWindow?.packageName?.toString()?.let { onForeground(it) }
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        connected = false
        prefs.sp.unregisterOnSharedPreferenceChangeListener(changes)
        handler.removeCallbacks(checkWindow)
        hideOverlay()
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) {}
    }

    // ---------- core logic ----------

    private fun onForeground(pkg: String) {
        if (pkg in ignore) return
        val remaining = prefs.remainingMs
        if (remaining == 0L || pkg == packageName || pkg in allowed || pkg !in prefs.blocked) {
            hideOverlay()
            return
        }
        if (overlay != null) return
        showOverlay()
        if (performGlobalAction(GLOBAL_ACTION_HOME)) {
            redirects++
        } else {
            try {
                startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (error: RuntimeException) {
                android.util.Log.w("StrictLock", "Home action failed", error)
            }
        }
        handler.removeCallbacks(dismiss)
        handler.postDelayed(dismiss, remaining.coerceAtMost(900L))
    }

    // ---------- overlay ----------

    private fun showOverlay() {
        if (overlay != null) return
        val tv = TextView(this).apply {
            text = getString(R.string.locked_message)
            textSize = 22f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF111111.toInt())
            setPadding(64, 64, 64, 64)
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        )
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).addView(tv, lp)
            overlay = tv
        } catch (error: RuntimeException) { android.util.Log.w("StrictLock", "Overlay failed", error) }
    }

    private fun hideOverlay() {
        handler.removeCallbacks(dismiss)
        overlay?.let {
            try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) } catch (_: Exception) {}
        }
        overlay = null
    }

    // ---------- essentials that must always work ----------

    private fun buildSets() {
        val sets = essentialPackages(this)
        allowed = sets.first
        ignore = sets.second
    }
}

internal fun essentialPackages(context: Context): Pair<Set<String>, Set<String>> {
        val pm = context.packageManager
        fun handlers(i: Intent) = pm.queryIntentActivities(i, 0).map { it.activityInfo.packageName }

        val settingsPkgs = (handlers(Intent(Settings.ACTION_SETTINGS)) + "com.android.settings").toSet()
        val homes = handlers(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        val dialer = try {
            (context.getSystemService(android.content.Context.TELECOM_SERVICE) as TelecomManager).defaultDialerPackage
        } catch (e: Exception) { null }
        val ime = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')

        val ignore = setOfNotNull(
            ime, "com.android.systemui", "android",
            "com.google.android.permissioncontroller", "com.android.permissioncontroller"
        )
        val allowed = settingsPkgs + homes + setOfNotNull(dialer) + setOf(
            // calls & emergency
            "com.android.phone", "com.android.server.telecom", "com.android.incallui",
            "com.google.android.dialer", "com.android.dialer", "com.samsung.android.incallui",
            "com.android.emergency", "com.android.cellbroadcastreceiver",
            "com.google.android.cellbroadcastreceiver",
            // uninstall dialog
            "com.google.android.packageinstaller", "com.android.packageinstaller",
            "com.samsung.android.packageinstaller", "com.miui.packageinstaller"
        )
        return allowed to ignore
}
