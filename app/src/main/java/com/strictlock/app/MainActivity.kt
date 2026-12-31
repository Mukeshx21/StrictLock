package com.strictlock.app

import android.graphics.*
import android.graphics.drawable.*
import android.graphics.drawable.shapes.RectShape
import android.view.*
import android.widget.FrameLayout
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private var svcStatus: TextView? = null
    private var statusView: TextView? = null
    private var chosen = setOf<String>()

    private val ticker = object : Runnable {
        override fun run() {
            updateStatus()
            handler.postDelayed(this, 1000)
        }
    }

    private var minutes = "5"
    private var agreed = false
    private var page = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        val state = savedInstanceState
        minutes = state?.getString("minutes") ?: "5"
        agreed = state?.getBoolean("agree") ?: false
        chosen = state?.getStringArrayList("apps")?.toSet() ?: emptySet()
        page = state?.getInt("page") ?: if (getPreferences(0).getBoolean("seen", false)) 2 else 0
        when {
            prefs.remainingMs > 0 -> buildStatusScreen()
            page == 2 -> buildSetupScreen()
            else -> intro()
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putString("minutes", minutes)
        out.putBoolean("agree", agreed)
        out.putStringArrayList("apps", ArrayList(chosen))
        out.putInt("page", page)
        super.onSaveInstanceState(out)
    }

    override fun onResume() {
        super.onResume()
        if (prefs.remainingMs > 0 && !BlockerService.connected && !FocusMonitor.running && FocusMonitor.ready(this))
            startForegroundService(Intent(this, FocusMonitor::class.java))
        handler.post(ticker)
    }
    override fun onPause() { super.onPause(); handler.removeCallbacks(ticker) }

    private fun screen(welcome: Boolean = false): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (welcome) Gravity.BOTTOM else Gravity.CENTER_VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(20))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
            addView(col)
        }
        val root = object : FrameLayout(this) {
            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                if (w == 0 || h == 0) return
                val glow = RadialGradient(w * (if (welcome) .72f else .09f), h * .06f,
                    h * (if (welcome) .57f else .44f),
                    intArrayOf(0xffd5e1ff.toInt(), 0xff84a8ff.toInt(), 0xff265bdb.toInt(), 0xff0c0b11.toInt()),
                    floatArrayOf(0f,.28f,.55f,1f), Shader.TileMode.CLAMP)
                background = ShapeDrawable(RectShape()).apply { paint.shader = glow }
            }
        }
        root.addView(scroll)
        setContentView(root)
        return col
    }

    private fun intro() {
        val first = page == 0
        val col = screen(true)
        col.addView(View(this), -1, dp(240))
        col.addView(label("◈  StrictLock", 19f, true))
        col.addView(label(if (first) "Own your time." else "Choose your apps.", 34f, true))
        col.addView(label(if (first) "Find your focus." else "Set a timer.", 34f, true).apply {
            setTextColor(0xff82aaff.toInt())
        })
        col.addView(label(if (first) "Spend less time scrolling. Block distracting apps while you work."
            else "Blocking starts immediately. Your apps unlock automatically when the timer ends."))
        col.addView(LinearLayout(this).apply {
            setPadding(0,dp(12),0,dp(28))
            repeat(2) { index ->
                addView(View(context).apply { background = pill(index == page) },
                    LinearLayout.LayoutParams(dp(if (index == page) 34 else 8),dp(7)).apply { marginEnd = dp(6) })
            }
        })
        col.addView(button(if (first) "Next" else "Set up StrictLock", true) {
            if (first) { page = 1; intro() } else buildSetupScreen()
        })
        col.addView(button(if (first) "Skip" else "Back") {
            if (first) buildSetupScreen() else { page = 0; intro() }
        })
    }

    private fun panel(title: String, subtitle: String): LinearLayout {
        val col = screen()
        col.addView(label("◈  StrictLock", 19f, true).apply { gravity = Gravity.CENTER })
        col.addView(label(title, 32f, true).apply { gravity = Gravity.CENTER })
        col.addView(label(subtitle).apply { gravity = Gravity.CENTER; setPadding(0,0,0,dp(24)) })
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xf51c1c20.toInt())
                setStroke(dp(1),0xff414145.toInt())
                cornerRadius = dp(30).toFloat()
            }
            setPadding(dp(18),dp(16),dp(18),dp(18))
        }
        col.addView(card)
        return card
    }

    private fun selection() = if (chosen.isEmpty()) "Choose apps" else "Selected apps · ${chosen.size}"

    private fun buildSetupScreen() {
        page = 2
        getPreferences(0).edit().putBoolean("seen",true).apply()
        val card = panel("Take control", "Block selected apps for a fixed time.")
        card.addView(label("Block duration in minutes", 17f, true))
        val limit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(minutes)
            contentDescription = "Time limit in minutes"
            setTextColor(Color.WHITE)
            textSize = 26f
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable?) { minutes = s.toString() }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            })
        }
        card.addView(limit)
        card.addView(LinearLayout(this).apply {
            listOf(5,15,30).forEach { n ->
                addView(button("$n min") { limit.setText(n.toString()) },
                    LinearLayout.LayoutParams(0,-2,1f))
            }
        })
        card.addView(label("Apps to block",17f,true))
        val pick = button(selection()) {}
        pick.setOnClickListener { pickApps(pick) }
        card.addView(pick)
        card.addView(label("").also { svcStatus = it })
        card.addView(button("Accessibility settings  ↗") { open(Settings.ACTION_ACCESSIBILITY_SETTINGS) })
        card.addView(button("Alternative blocking permissions") {
            AlertDialog.Builder(this).setTitle("Use alternative blocking?")
                .setMessage("If Accessibility cannot connect, allow Usage Access to identify the current app and Display over other apps to cover selected apps. Data stays on this device. Tap this button again for the second permission.")
                .setPositiveButton("Open settings") { _, _ ->
                    val action = if (!FocusMonitor.usageAllowed(this)) Settings.ACTION_USAGE_ACCESS_SETTINGS
                        else Settings.ACTION_MANAGE_OVERLAY_PERMISSION
                    try { startActivity(Intent(action, android.net.Uri.parse("package:$packageName"))) }
                    catch (_: Exception) { open(action) }
                }.setNegativeButton("Cancel", null).show()
        })
        card.addView(button("Battery settings  ↗") { open(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) })
        card.addView(CheckBox(this).apply {
            isChecked = agreed
            setOnCheckedChangeListener { _, checked -> agreed = checked }
            text = "I cannot cancel in StrictLock. Android still allows disabling the service or uninstalling."
            setTextColor(Color.WHITE)
            setPadding(dp(8),dp(14),0,dp(18))
        })
        card.addView(button("Start strict mode", true) { start(minutes, agreed) })
        updateStatus()
    }

    private fun buildStatusScreen() {
        chosen = prefs.blocked
        val card = panel("Your focus", selection())
        card.addView(label("",27f,true).also { statusView = it })
        card.addView(label("").also { svcStatus = it })
        card.addView(label("Your apps unlock automatically. Leaving this screen keeps the timer running."))
        card.addView(button("Accessibility settings",true) { open(Settings.ACTION_ACCESSIBILITY_SETTINGS) })
        updateStatus()
    }

    private fun updateStatus() {
        svcStatus?.text =
            when {
                BlockerService.connected -> "Blocker connected ? Home actions: " + BlockerService.redirects
                FocusMonitor.ready(this) -> if (prefs.remainingMs == 0L || FocusMonitor.running) "Alternative blocker ready" else "Monitor stopped. Reopen to resume."
                serviceEnabled() -> "Blocker disconnected. Reconnect in Accessibility."
                else -> "Accessibility service: OFF (required)"
            }
        val view = statusView ?: return
        val left = prefs.remainingMs
        if (left == 0L) {
            statusView = null
            agreed = false
            buildSetupScreen()
            return
        }
        val seconds = (left - 1) / 1000 + 1
        view.text = "%d:%02d remaining".format(seconds / 60, seconds % 60)
    }

    // ---------- actions ----------

    private fun start(minutesText: String, agreed: Boolean) {
        val minutes = minutesText.toLongOrNull() ?: 0L
        if (minutes <= 0 || minutes > (Long.MAX_VALUE - System.currentTimeMillis()) / 60_000L) return toast("Enter a valid minute limit")
        if (chosen.isEmpty()) return toast("Choose at least one app")
        if (!agreed) return toast("Please tick the checkbox")
        if (!serviceEnabled() && !FocusMonitor.ready(this)) {
            toast("Enable the Accessibility service first")
            open(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            return
        }
        if (!BlockerService.connected && !FocusMonitor.ready(this)) return toast("Wait for the blocker to connect")
        AlertDialog.Builder(this)
            .setTitle("Start strict mode?")
            .setMessage("Block selected apps immediately for $minutes min? You cannot cancel in StrictLock.")
            .setPositiveButton("Start") { _, _ ->
                if (!BlockerService.connected && !FocusMonitor.ready(this)) return@setPositiveButton toast("Blocker disconnected")
                prefs.start(minutes, chosen)
                if (!BlockerService.connected) startForegroundService(Intent(this, FocusMonitor::class.java))
                buildStatusScreen()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickApps(btn: Button) {
        val pm = packageManager
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        )
            .filter { it.activityInfo.packageName != packageName }
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
        val checked = BooleanArray(apps.size) { apps[it].second in chosen }
        AlertDialog.Builder(this)
            .setTitle("Apps to block")
            .setMultiChoiceItems(apps.map { it.first }.toTypedArray(), checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("OK") { _, _ ->
                chosen = apps.filterIndexed { i, _ -> checked[i] }.map { it.second }.toSet()
                btn.text = selection()
            }
            .show()
    }

    private fun serviceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.startsWith("$packageName/") }
    }

    private fun open(action: String) {
        try {
            startActivity(Intent(action))
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    // ---------- tiny UI helpers ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun pill(primary: Boolean) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
        if (primary) intArrayOf(0xff154fe2.toInt(),0xff3579ea.toInt(),0xff2356d6.toInt())
        else intArrayOf(0xff303035.toInt(),0xff303035.toInt())).apply {
        cornerRadius = dp(26).toFloat()
    }

    private fun label(s: String, size: Float = 16f, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        setPadding(0, dp(6), 0, dp(6))
        setTextColor(if (bold) Color.WHITE else 0xffc8c8d2.toInt())
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun button(s: String, primary: Boolean = false, action: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        setTextColor(Color.WHITE)
        textSize = if (primary) 17f else 15f
        background = InsetDrawable(RippleDrawable(android.content.res.ColorStateList.valueOf(0x44ffffff),
            pill(primary), null), dp(2), dp(4), dp(2), dp(4))
        minHeight = dp(if (primary) 64 else 56)
        setPadding(dp(6),dp(10),dp(6),dp(10))
        setOnClickListener { action() }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
