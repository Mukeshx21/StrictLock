package com.strictlock.app

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

class Prefs(context: Context) {
    private val app = context.applicationContext
    internal val sp = app.getSharedPreferences("focus_sessions", Context.MODE_PRIVATE)
    private val boot = Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)

    val blocked: Set<String>
        get() = sp.getStringSet("apps", emptySet()) ?: emptySet()

    val remainingMs: Long
        get() {
            val left = if (boot >= 0 && boot == sp.getInt("boot", -2))
                sp.getLong("end", 0) - SystemClock.elapsedRealtime()
            else sp.getLong("wallEnd", 0) - System.currentTimeMillis()
            return left.coerceIn(0L, sp.getLong("duration", 0))
        }

    // Called on the main thread. Stale setup screens cannot replace a running session.
    fun start(minutes: Long, apps: Set<String>) {
        if (remainingMs > 0 || apps.isEmpty() || minutes <= 0) return
        val wall = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        if (minutes > (Long.MAX_VALUE - maxOf(wall, elapsed)) / 60000L) return
        val duration = minutes * 60000L
        sp.edit().putStringSet("apps", HashSet(apps)).putInt("boot", boot)
            .putLong("end", elapsed + duration).putLong("wallEnd", wall + duration)
            .putLong("duration", duration).apply()
    }
}
