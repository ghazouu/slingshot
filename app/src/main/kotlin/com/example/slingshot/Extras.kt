package com.example.slingshot

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

private const val DIALOG_THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert

/** App-drawer categories: picked automatically, and the user can move any app to another one. */
object AppCategories {
    val names = listOf("All", "Favourites", "Social", "Media", "Games", "Work", "Tools", "Other")
    val assignable = listOf("Social", "Media", "Games", "Work", "Tools", "Other")

    fun auto(pkg: String, info: ApplicationInfo): String {
        if (Build.VERSION.SDK_INT >= 26) {
            when (info.category) {
                ApplicationInfo.CATEGORY_SOCIAL -> return "Social"
                ApplicationInfo.CATEGORY_AUDIO,
                ApplicationInfo.CATEGORY_VIDEO,
                ApplicationInfo.CATEGORY_IMAGE -> return "Media"
                ApplicationInfo.CATEGORY_GAME -> return "Games"
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> return "Work"
                ApplicationInfo.CATEGORY_NEWS,
                ApplicationInfo.CATEGORY_MAPS -> return "Tools"
            }
        }
        val p = pkg.lowercase()
        fun has(vararg k: String): Boolean = k.any { p.contains(it) }
        return when {
            has("whatsapp", "instagram", "facebook", "telegram", "twitter", "snapchat",
                "discord", "reddit", "linkedin", "messenger", "signal", "threads") -> "Social"
            has("spotify", "youtube", "music", "video", "netflix", "vlc", "gallery",
                "photos", "camera", "player", "podcast") -> "Media"
            has("game", "supercell", "roblox", "pubg", "minecraft", "chess", "ludo") -> "Games"
            has("office", "docs", "sheets", "slides", "mail", "calendar", "drive",
                "notion", "slack", "teams", "zoom") -> "Work"
            (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 -> "Tools"
            has("calculator", "clock", "file", "settings", "browser", "chrome", "weather", "vpn") -> "Tools"
            else -> "Other"
        }
    }
}

/**
 * Gestures on the empty home area:
 * double-tap, swipe up / down / left / right.
 */
class SwipeGestures(
    private val density: Float,
    private val onDoubleTap: () -> Unit,
    private val onUp: () -> Unit,
    private val onDown: () -> Unit,
    private val onLeft: () -> Unit,
    private val onRight: () -> Unit,
    private val onDiagUp: () -> Unit = {},
    private val onDiagDown: () -> Unit = {}
) {
    private var downX = 0f
    private var downY = 0f
    private var downT = 0L
    private var lastTapT = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f

    fun onTouch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                downT = SystemClock.uptimeMillis()
            }
            MotionEvent.ACTION_UP -> finish(e.rawX, e.rawY)
        }
    }

    private fun finish(x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        if (now - downT > 700L) return // long press, not a gesture
        val dx = x - downX
        val dy = y - downY
        val adx = Math.abs(dx)
        val ady = Math.abs(dy)
        val far = 80f * density

        if (ady > far && ady > adx * 1.5f) {
            if (dy < 0) onUp() else onDown()
            return
        }
        if (adx > far && adx > ady * 1.5f) {
            if (dx < 0) onLeft() else onRight()
            return
        }
        if (adx > far && ady > far) {
            if (dy < 0) onDiagUp() else onDiagDown()
            return
        }
        if (adx < 16f * density && ady < 16f * density) {
            val near = Math.abs(x - lastTapX) < 48f * density && Math.abs(y - lastTapY) < 48f * density
            if (now - lastTapT < 350L && near) {
                lastTapT = 0L
                onDoubleTap()
            } else {
                lastTapT = now
                lastTapX = x
                lastTapY = y
            }
        }
    }
}

/** Simple persistent todo list (shown as the ring on the dashboard). */
class TodoManager(
    private val act: Activity,
    private val prefs: SharedPreferences,
    private val onChange: () -> Unit
) {
    fun load(): MutableList<Pair<Boolean, String>> =
        prefs.getString("todos", "")!!.split("\n")
            .filter { it.length > 2 }
            .map { (it[0] == '1') to it.substring(2) }
            .toMutableList()

    fun save(list: List<Pair<Boolean, String>>) {
        prefs.edit()
            .putString("todos", list.joinToString("\n") { (if (it.first) "1:" else "0:") + it.second })
            .apply()
    }

    fun showDialog() {
        val items = load()
        val labels = items.map { it.second }.toTypedArray()
        val checked = items.map { it.first }.toBooleanArray()

        AlertDialog.Builder(act, DIALOG_THEME)
            .setTitle(if (items.isEmpty()) "Todo (empty)" else "Todo")
            .setMultiChoiceItems(labels, checked) { _, which, on ->
                items[which] = on to items[which].second
                save(items)
                onChange()
            }
            .setNeutralButton("Add") { _, _ -> promptAdd() }
            .setNegativeButton("Clear done") { _, _ ->
                save(items.filter { !it.first })
                onChange()
            }
            .setPositiveButton("Close", null)
            .show()
    }

    private fun promptAdd() {
        val d = act.resources.displayMetrics.density
        val input = EditText(act).apply {
            hint = "New task"
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            setPadding((20 * d).toInt(), (12 * d).toInt(), (20 * d).toInt(), (12 * d).toInt())
        }
        AlertDialog.Builder(act, DIALOG_THEME)
            .setTitle("Add task")
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                val t = input.text.toString().trim().replace("\n", " ")
                if (t.isNotEmpty()) {
                    val list = load()
                    list.add(false to t)
                    save(list)
                    onChange()
                }
                showDialog()
            }
            .setNegativeButton("Cancel") { _, _ -> showDialog() }
            .show()
    }
}

/** Accent colour presets. Applied after the launcher restarts. */
object Theme {
    val accents = listOf(
        "Mint" to Color.rgb(105, 220, 195),
        "Violet" to Color.rgb(180, 140, 255),
        "Amber" to Color.rgb(255, 190, 90),
        "Rose" to Color.rgb(255, 120, 150),
        "Sky" to Color.rgb(110, 170, 240)
    )

    fun accent(p: SharedPreferences): Int =
        Design.of(p).accent ?: accents[p.getInt("accent", 0).coerceIn(0, accents.size - 1)].second

    private fun scale(c: Int, f: Float): Int =
        Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    fun dim(p: SharedPreferences): Int = scale(accent(p), 0.4f)
    fun deep(p: SharedPreferences): Int = scale(accent(p), 0.16f)
}

/** Icon shapes for dock + drawer: 0 = as-is, 1 = circle, 2 = rounded square. */
object IconShape {
    val names = listOf("Original", "Circle", "Squircle")

    fun apply(v: ImageView, shape: Int, bg: Int, sizePx: Int) {
        if (shape == 0) {
            v.clipToOutline = false
            v.background = null
            v.setPadding(0, 0, 0, 0)
            return
        }
        v.setBackgroundColor(bg)
        val pad = (sizePx * 0.12f).toInt()
        v.setPadding(pad, pad, pad, pad)
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (shape == 1) outline.setOval(0, 0, view.width, view.height)
                else outline.setRoundRect(0, 0, view.width, view.height, view.width * 0.28f)
            }
        }
        v.clipToOutline = true
    }
}

/** Launcher settings: theme, icon shape, icon sizes and how many favourites fit in the dock. */
fun showLauncherSettings(act: Activity, prefs: SharedPreferences, onApply: () -> Unit) {
    val d = act.resources.displayMetrics.density
    val pad = { v: Int -> (v * d).toInt() }
    val box = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(pad(20), pad(12), pad(20), pad(4))
    }
    val mint = Theme.accent(prefs)

    fun slider(label: String, lo: Int, hi: Int, value: Int, unit: String): SeekBar {
        val title = TextView(act).apply {
            text = "$label: $value$unit"
            textSize = 12f
            setTextColor(Color.WHITE)
            setPadding(0, pad(10), 0, 0)
        }
        val bar = SeekBar(act)
        bar.max = hi - lo
        bar.progress = value - lo
        bar.progressTintList = ColorStateList.valueOf(mint)
        bar.thumbTintList = ColorStateList.valueOf(mint)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                title.text = "$label: ${p + lo}$unit"
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(title)
        box.addView(bar)
        return bar
    }

    /** A row of selectable text chips; returns the selection holder. */
    fun chips(label: String, names: List<String>, colors: List<Int>?, current: Int): IntArray {
        box.addView(TextView(act).apply {
            text = label
            textSize = 12f
            setTextColor(Color.WHITE)
            setPadding(0, pad(12), 0, pad(2))
        })
        val sel = intArrayOf(current)
        val views = mutableListOf<TextView>()
        fun paint() {
            views.forEachIndexed { i, v ->
                v.alpha = if (i == sel[0]) 1f else 0.4f
                v.paintFlags = if (i == sel[0]) v.paintFlags or Paint.UNDERLINE_TEXT_FLAG
                else v.paintFlags and Paint.UNDERLINE_TEXT_FLAG.inv()
            }
        }
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        names.forEachIndexed { i, n ->
            val t = TextView(act).apply {
                text = n
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (colors != null) colors[i] else Color.WHITE)
                setPadding(pad(10), pad(6), pad(10), pad(6))
            }
            t.setOnClickListener {
                sel[0] = i
                paint()
            }
            views.add(t)
            row.addView(t)
        }
        paint()
        val scroll = HorizontalScrollView(act)
        scroll.isHorizontalScrollBarEnabled = false
        scroll.addView(row)
        box.addView(scroll)
        return sel
    }

    val accentSel = chips("Accent colour", Theme.accents.map { it.first }, Theme.accents.map { it.second },
        prefs.getInt("accent", 0))
    val shapeSel = chips("Icon shape", IconShape.names, null, prefs.getInt("icon_shape", 0))
    val dockBar = slider("Dock icon size", 24, 56, prefs.getInt("fav_dp", 30), "dp")
    val drawerBar = slider("App drawer icon size", 32, 72, prefs.getInt("drawer_dp", 42), "dp")
    val favBar = slider("Max dock favourites", 3, 12, prefs.getInt("max_favs", 5), "")

    box.addView(TextView(act).apply {
        text = "\nGestures on the home screen:\n" +
            "double-tap  dashboard\n" +
            "swipe up  widgets\n" +
            "swipe down  notifications\n" +
            "swipe left  shortcuts\n" +
            "swipe right  all apps\n" +
            "diagonal up  quests & Boo\n" +
            "diagonal down  brain dump"
        textSize = 11f
        setTextColor(Color.rgb(140, 153, 170))
    })

    val scrollAll = ScrollView(act)
    scrollAll.addView(box)

    AlertDialog.Builder(act, DIALOG_THEME)
        .setTitle("Launcher settings")
        .setView(scrollAll)
        .setPositiveButton("Apply") { _, _ ->
            prefs.edit()
                .putInt("accent", accentSel[0])
                .putInt("icon_shape", shapeSel[0])
                .putInt("fav_dp", dockBar.progress + 24)
                .putInt("drawer_dp", drawerBar.progress + 32)
                .putInt("max_favs", favBar.progress + 3)
                .apply()
            onApply()
        }
        .setNegativeButton("Cancel", null)
        .show()
}

/** Focus mode: a countdown that hides distracting categories and (if allowed) turns on Do Not Disturb. */
class FocusManager(private val prefs: SharedPreferences) {
    fun remainingMs(): Long =
        (prefs.getLong("focus_end", 0L) - System.currentTimeMillis()).coerceAtLeast(0L)

    fun active(): Boolean = remainingMs() > 0L

    fun fraction(): Float {
        val total = prefs.getLong("focus_total", 1L)
        return if (total <= 0L) 0f else (remainingMs().toFloat() / total).coerceIn(0f, 1f)
    }

    fun start(minutes: Int) {
        val ms = minutes * 60000L
        prefs.edit()
            .putLong("focus_end", System.currentTimeMillis() + ms)
            .putLong("focus_total", ms)
            .apply()
    }

    fun stop() {
        prefs.edit().putLong("focus_end", 0L).apply()
    }

    fun blocked(): Set<String> =
        prefs.getStringSet("focus_cats", null)?.toSet() ?: setOf("Social", "Games")

    fun setBlocked(s: Set<String>) {
        prefs.edit().putStringSet("focus_cats", HashSet(s)).apply()
    }

    fun isBlockedCat(cat: String): Boolean = active() && blocked().contains(cat)
}

fun showFocusDialog(act: Activity, focus: FocusManager, onStart: (Int) -> Unit) {
    val cats = AppCategories.assignable.toTypedArray()
    val chosen = focus.blocked().toMutableSet()
    val checked = BooleanArray(cats.size) { chosen.contains(cats[it]) }

    AlertDialog.Builder(act, DIALOG_THEME)
        .setTitle("Focus mode - hide these apps")
        .setMultiChoiceItems(cats, checked) { _, which, on ->
            if (on) chosen.add(cats[which]) else chosen.remove(cats[which])
        }
        .setPositiveButton("25 min") { _, _ ->
            focus.setBlocked(chosen)
            onStart(25)
        }
        .setNeutralButton("50 min") { _, _ ->
            focus.setBlocked(chosen)
            onStart(50)
        }
        .setNegativeButton("Cancel", null)
        .show()
}

/** Widget chooser popup (searchable). Calls onPick with the chosen provider. */
fun openWidgetPicker(
    act: Activity,
    anchor: View,
    manager: AppWidgetManager,
    accent: Int,
    onPick: (AppWidgetProviderInfo) -> Unit
): PopupWindow {
    val d = act.resources.displayMetrics.density
    fun dp(v: Int): Int = (v * d).toInt()
    fun rounded(color: Int, r: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(r).toFloat()
        }

    val dark = Color.rgb(16, 25, 32)
    val cardBg = Color.rgb(11, 18, 24)
    val muted = Color.rgb(140, 153, 170)
    val pm = act.packageManager

    val box = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(dark, 22)
        setPadding(dp(14), dp(14), dp(14), dp(14))
    }
    box.addView(TextView(act).apply {
        text = "ADD WIDGET"
        textSize = 12.5f
        setTextColor(accent)
        typeface = Typeface.MONOSPACE
        setPadding(0, 0, 0, dp(8))
    })

    val searchBox = EditText(act).apply {
        hint = "Search widgets..."
        setTextColor(Color.WHITE)
        setHintTextColor(muted)
        textSize = 13f
        typeface = Typeface.MONOSPACE
        isSingleLine = true
        background = rounded(cardBg, 14)
        setPadding(dp(12), dp(8), dp(12), dp(8))
    }
    box.addView(searchBox, LinearLayout.LayoutParams(-1, dp(42)).apply { bottomMargin = dp(8) })

    val scroll = ScrollView(act)
    val list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
    scroll.addView(list)
    box.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

    val pw = PopupWindow(
        box, dp(300),
        minOf(dp(500), act.resources.displayMetrics.heightPixels - dp(80)),
        true
    )

    val providers = manager.installedProviders.sortedBy { it.loadLabel(pm).lowercase() }

    fun populate(query: String) {
        list.removeAllViews()
        val filtered = if (query.isEmpty()) providers else providers.filter {
            it.loadLabel(pm).contains(query, true) || it.provider.packageName.contains(query, true)
        }
        if (filtered.isEmpty()) {
            list.addView(TextView(act).apply {
                text = "No matching widgets found"
                textSize = 12f
                typeface = Typeface.MONOSPACE
                setTextColor(muted)
                gravity = Gravity.CENTER
                setPadding(0, dp(30), 0, dp(30))
            })
            return
        }
        filtered.forEach { info ->
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(cardBg, 14)
                setPadding(dp(10), dp(8), dp(10), dp(8))
            }
            val icon = ImageView(act)
            icon.setImageDrawable(
                try { info.loadIcon(act, act.resources.displayMetrics.densityDpi) } catch (_: Exception) { null }
            )
            row.addView(icon, LinearLayout.LayoutParams(dp(28), dp(28)))
            row.addView(TextView(act).apply {
                text = info.loadLabel(pm)
                textSize = 13f
                setTextColor(Color.WHITE)
                typeface = Typeface.MONOSPACE
                setPadding(dp(8), 0, dp(6), 0)
            }, LinearLayout.LayoutParams(0, -2, 1f))

            val cw = maxOf((((info.minWidth / d) + 25) / 70).toInt(), 1)
            val ch = maxOf((((info.minHeight / d) + 25) / 70).toInt(), 1)
            row.addView(TextView(act).apply {
                text = "$cw\u00d7$ch"
                textSize = 10f
                setTextColor(muted)
                typeface = Typeface.MONOSPACE
            })
            row.setOnClickListener {
                pw.dismiss()
                onPick(info)
            }
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
    }
    populate("")

    searchBox.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            populate(s.toString().trim())
        }
        override fun afterTextChanged(s: android.text.Editable?) {}
    })

    pw.setBackgroundDrawable(rounded(dark, 22))
    pw.isOutsideTouchable = true
    pw.elevation = dp(20).toFloat()
    pw.showAtLocation(anchor, Gravity.CENTER, 0, 0)
    return pw
}

/** Boo's brain: mood follows battery / charging / time / focus; reacts to taps, unlocks and notifications. */
class GhostController(
    private val ghost: GhostView,
    private val says: TextView,
    private val handler: Handler,
    private val density: Float,
    private val prefs: SharedPreferences,
    private val battery: () -> Float,
    private val charging: () -> Boolean
) {
    var focusing = false
    private var taps = 0
    private var lastTap = 0L
    private var speaking = false
    private val reset = Runnable {
        speaking = false
        says.text = defaultLine()
    }

    private fun today(): Int {
        val c = java.util.Calendar.getInstance()
        return c.get(java.util.Calendar.YEAR) * 1000 + c.get(java.util.Calendar.DAY_OF_YEAR)
    }

    fun unlocks(): Int =
        if (prefs.getInt("unlock_day", 0) == today()) prefs.getInt("unlocks", 0) else 0

    fun onUnlock() {
        val n = unlocks() + 1
        prefs.edit().putInt("unlock_day", today()).putInt("unlocks", n).apply()
        if (n > prefs.getInt("g_best_unlocks", 0)) prefs.edit().putInt("g_best_unlocks", n).apply()
    }

    private fun defaultLine(): String = when {
        focusing -> "focus mode"
        ghost.mood == GhostView.SLEEPY -> "zzz..."
        ghost.mood == GhostView.SCARED -> "low battery!"
        ghost.mood == GhostView.HAPPY -> "charging \u2665"
        unlocks() > 0 -> "chill \u00b7 ${unlocks()} unlocks"
        else -> "chill"
    }

    fun updateMood() {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        ghost.mood = when {
            focusing -> GhostView.CHILL
            charging() -> GhostView.HAPPY
            battery() < 0.15f -> GhostView.SCARED
            hour < 6 -> GhostView.SLEEPY
            else -> GhostView.CHILL
        }
        if (!speaking) says.text = defaultLine()
    }

    private fun hop() {
        ghost.animate().cancel()
        ghost.animate().translationY(-10f * density).setDuration(110)
            .withEndAction { ghost.animate().translationY(0f).setDuration(150).start() }
            .start()
    }

    private fun say(msg: String) {
        says.text = msg
        speaking = true
        handler.removeCallbacks(reset)
        handler.postDelayed(reset, 3500L)
    }

    fun onNotification(app: String) {
        hop()
        say(if (focusing) "shh... focus!" else "ding! $app")
    }

    fun nudge(msg: String) {
        hop()
        say(msg)
    }

    fun cheer(msg: String) {
        hop()
        ghost.party()
        say(msg)
    }

    fun setGrowth(scale: Float) {
        ghost.scaleX = scale
        ghost.scaleY = scale
    }

    fun celebrate() {
        hop()
        ghost.party()
        say("session done! \u2665")
    }

    fun tap() {
        prefs.edit().putInt("g_tot_pokes", prefs.getInt("g_tot_pokes", 0) + 1).apply()
        val now = SystemClock.elapsedRealtime()
        taps = if (now - lastTap < 1500L) taps + 1 else 1
        lastTap = now
        hop()

        val msg: String
        if (taps >= 7) {
            taps = 0
            ghost.party()
            msg = "PARTY MODE!!"
        } else if (taps == 3) {
            if (ghost.mood == GhostView.CHILL) {
                ghost.glassesOn = false
                handler.postDelayed({ ghost.glassesOn = true }, 1500L)
            }
            msg = "peekaboo!"
        } else if (Math.random() < 0.3) {
            val n = unlocks()
            msg = if (n > 80) "$n unlocks. touch grass?" else "unlocked $n times today"
        } else {
            val lines = when (ghost.mood) {
                GhostView.SLEEPY -> listOf("5 more minutes...", "go to bed.", "zzz...")
                GhostView.SCARED -> listOf("feed me power!", "plug me in!!", "so... tired...")
                GhostView.HAPPY -> listOf("mmm electricity", "so cozy \u2665", "nom nom amps")
                else -> listOf("boo.", "deal with it.", "vibing.", "nice launcher.", "i'm at ${(battery() * 100).toInt()}%")
            }
            msg = lines.random()
        }
        say(msg)
    }
}
