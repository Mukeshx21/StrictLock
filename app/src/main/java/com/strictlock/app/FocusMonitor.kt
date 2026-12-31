package com.strictlock.app

import android.app.*
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

class FocusMonitor : Service() {
    companion object {
        var running = false
            private set
        fun usageAllowed(c: Context): Boolean {
            val ops = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
        }
        fun ready(c: Context) = usageAllowed(c) && Settings.canDrawOverlays(c)
    }

    private val prefs by lazy { Prefs(this) }
    private val wm by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private val usage by lazy { getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager }
    private val exempt by lazy { essentialPackages(this).first + packageName }
    private val handler = Handler(Looper.getMainLooper())
    private var cover: TextView? = null
    private var since = System.currentTimeMillis()
    private var active: String? = null

    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("focus", "Active focus timer", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "focus").setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("StrictLock focus session").setContentText("Monitoring selected apps until the timer ends")
            .setContentIntent(open).setOngoing(true).build())
        running = true
        handler.removeCallbacks(poll)
        poll.run()
        return START_NOT_STICKY
    }

    private val poll = object : Runnable {
        override fun run() {
            val left = prefs.remainingMs
            if (left == 0L || !ready(this@FocusMonitor) || BlockerService.connected) {
                clearCover()
                stopSelf()
                return
            }
            val now = System.currentTimeMillis()
            val events = usage.queryEvents(minOf(since, now - 1000), now)
            since = now
            val event = UsageEvents.Event()
            while (events != null && events.hasNextEvent()) {
                events.getNextEvent(event)
                when (event.eventType) {
                    UsageEvents.Event.MOVE_TO_FOREGROUND -> active = event.packageName
                    UsageEvents.Event.MOVE_TO_BACKGROUND -> if (active == event.packageName) active = null
                }
            }
            val pkg = active
            if (pkg != null && pkg !in exempt && pkg in prefs.blocked &&
                (getSystemService(POWER_SERVICE) as PowerManager).isInteractive &&
                !(getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked) {
                if (cover == null) showCover()
            } else clearCover()
            handler.postDelayed(this, left.coerceAtMost(250L))
        }
    }

    private fun showCover() {
        val view = TextView(this).apply {
            text = getString(R.string.locked_message) + "\n\nTap to return Home"
            gravity = Gravity.CENTER
            setBackgroundColor(0xff0c1431.toInt())
            setTextColor(-1)
            setPadding(64,64,64,64)
            textSize = 22f
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        try {
            wm.addView(view, WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.OPAQUE))
            cover = view
        } catch (error: RuntimeException) {
            android.util.Log.w("StrictLock", "Cannot display focus screen", error)
            stopSelf()
        }
    }

    private fun clearCover() {
        cover?.let { wm.removeViewImmediate(it) }
        cover = null
    }

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        clearCover()
        running = false
        super.onDestroy()
    }
}
