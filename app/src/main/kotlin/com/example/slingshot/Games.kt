package com.example.slingshot

import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.Random

private const val GAME_DIALOG = android.R.style.Theme_DeviceDefault_Dialog_Alert

// ---------------------------------------------------------------
// Model
// ---------------------------------------------------------------

data class ShopItem(val id: String, val name: String, val slot: String, val cost: Int)

data class QuestState(
    val index: Int,
    val kind: Int,
    val title: String,
    val target: Int,
    val progress: Int,
    val done: Boolean,
    val failed: Boolean
)

class WeekStats(
    val tasks: Int,
    val focus: Int,
    val xp: Int,
    val quests: Int,
    val activeDays: Int,
    val bestDay: String
)

// ---------------------------------------------------------------
// Game engine: XP, levels, streaks, quests, boss, shop, review, feedback
// ---------------------------------------------------------------

object Game {
    val SLOTS = listOf("hat", "wall", "left", "right", "front")
    val SLOT_NAMES = mapOf(
        "hat" to "HATS", "wall" to "WALL", "left" to "LEFT CORNER",
        "right" to "RIGHT CORNER", "front" to "FLOOR"
    )
    val SHOP = listOf(
        ShopItem("hat_cap", "Cap", "hat", 50),
        ShopItem("hat_top", "Top hat", "hat", 40),
        ShopItem("hat_grad", "Grad cap", "hat", 80),
        ShopItem("hat_crown", "Crown", "hat", 150),
        ShopItem("wall_paint", "Painting", "wall", 30),
        ShopItem("wall_clock", "Clock", "wall", 50),
        ShopItem("wall_window", "Window", "wall", 60),
        ShopItem("wall_moon", "Moon", "wall", 90),
        ShopItem("left_plant", "Plant", "left", 25),
        ShopItem("left_candle", "Candle", "left", 35),
        ShopItem("left_books", "Books", "left", 45),
        ShopItem("left_guitar", "Guitar", "left", 100),
        ShopItem("right_couch", "Couch", "right", 70),
        ShopItem("right_desk", "Desk", "right", 110),
        ShopItem("right_bed", "Bed", "right", 120),
        ShopItem("right_game", "Console", "right", 140),
        ShopItem("front_coffee", "Coffee", "front", 20),
        ShopItem("front_shroom", "Mushroom", "front", 30),
        ShopItem("front_turtle", "Turtle", "front", 80),
        ShopItem("front_cat", "Cat", "front", 200)
    )
    val STAGE_NAMES = listOf("Wisp", "Ghostling", "Spectre", "Phantom King")
    private val BOSSES = (0..6).map { "boss_$it" }

    private var store: SharedPreferences? = null
    private var lastTick = 0L
    private val dayFmt = SimpleDateFormat("yyyyMMdd", Locale.US)

    /** (message, party?) - MainActivity routes this to Boo. */
    var listener: ((String, Boolean) -> Unit)? = null

    private fun prefs(ctx: Context): SharedPreferences {
        val s = store
        if (s != null) return s
        val n = ctx.applicationContext.getSharedPreferences("astral", Context.MODE_PRIVATE)
        store = n
        return n
    }

    private fun emit(msg: String, party: Boolean) {
        listener?.invoke(msg, party)
    }

    // ---------- day helpers ----------

    fun dayKey(ms: Long = System.currentTimeMillis()): String = dayFmt.format(Date(ms))

    private fun keyAgo(days: Int): String {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_MONTH, -days)
        return dayFmt.format(c.time)
    }

    private fun todayCode(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    }

    fun stat(ctx: Context, kind: String, key: String): Int = prefs(ctx).getInt("g_${kind}_$key", 0)

    private fun bump(ctx: Context, kind: String, key: String, by: Int) {
        val s = prefs(ctx)
        val k = "g_${kind}_$key"
        s.edit().putInt(k, s.getInt(k, 0) + by).apply()
    }

    fun unlocksToday(ctx: Context): Int {
        val s = prefs(ctx)
        return if (s.getInt("unlock_day", 0) == todayCode()) s.getInt("unlocks", 0) else 0
    }

    // ---------- xp / levels ----------

    fun xp(ctx: Context): Int = prefs(ctx).getInt("g_xp", 0)
    fun spirit(ctx: Context): Int = prefs(ctx).getInt("g_sp", 0)
    fun focusTotal(ctx: Context): Int = prefs(ctx).getInt("g_focus_total", 0)
    fun bossWins(ctx: Context): Int = prefs(ctx).getInt("g_boss_wins", 0)

    fun levelOf(xp: Int): Int = 1 + Math.sqrt(xp / 40.0).toInt()
    fun levelFloor(level: Int): Int = 40 * (level - 1) * (level - 1)
    fun levelCeil(level: Int): Int = 40 * level * level

    // ---------- lifetime counters (Boo + you) ----------

    fun total(ctx: Context, key: String): Int = prefs(ctx).getInt("g_tot_$key", 0)
    fun best(ctx: Context, key: String): Int = prefs(ctx).getInt("g_best_$key", 0)

    fun addTotal(ctx: Context, key: String, by: Int = 1) {
        val s = prefs(ctx)
        s.edit().putInt("g_tot_$key", s.getInt("g_tot_$key", 0) + by).apply()
    }

    fun recordBest(ctx: Context, key: String, value: Int) {
        val s = prefs(ctx)
        if (value > s.getInt("g_best_$key", 0)) s.edit().putInt("g_best_$key", value).apply()
    }

    fun ensureBorn(ctx: Context) {
        val s = prefs(ctx)
        if (s.getLong("g_born", 0L) == 0L) s.edit().putLong("g_born", System.currentTimeMillis()).apply()
    }

    fun daysSinceBorn(ctx: Context): Int {
        val born = prefs(ctx).getLong("g_born", 0L)
        if (born == 0L) return 1
        return ((System.currentTimeMillis() - born) / Dates.DAY).toInt() + 1
    }

    /** Pays out a finished custom quest. Called by CustomQuests. */
    fun questCleared(ctx: Context, title: String, reward: Int) {
        addTotal(ctx, "quests")
        bump(ctx, "q", dayKey(), 1)
        award(ctx, reward)
        emit("quest done: $title +$reward", false)
        fx(ctx, 1)
    }

    private fun award(ctx: Context, amount: Int) {
        if (amount <= 0) return
        val s = prefs(ctx)
        val before = levelOf(s.getInt("g_xp", 0))
        val total = s.getInt("g_xp", 0) + amount
        s.edit().putInt("g_xp", total).putInt("g_sp", s.getInt("g_sp", 0) + amount).apply()
        bump(ctx, "x", dayKey(), amount)
        val after = levelOf(total)
        if (after > before) {
            emit("LEVEL UP! level $after", true)
            fx(ctx, 2)
        }
    }

    // ---------- Boo's growth ----------

    fun stage(ctx: Context): Int {
        val m = focusTotal(ctx)
        return when {
            m < 120 -> 0
            m < 600 -> 1
            m < 1800 -> 2
            else -> 3
        }
    }

    fun ghostScale(ctx: Context): Float = 1f + 0.08f * stage(ctx)

    // ---------- streak ----------

    private fun activeOn(ctx: Context, c: Calendar): Boolean {
        val k = dayFmt.format(c.time)
        return stat(ctx, "t", k) + stat(ctx, "f", k) > 0
    }

    fun streak(ctx: Context): Int {
        val c = Calendar.getInstance()
        if (!activeOn(ctx, c)) c.add(Calendar.DAY_OF_MONTH, -1) // today may still be coming
        var n = 0
        while (n < 1000 && activeOn(ctx, c)) {
            n++
            c.add(Calendar.DAY_OF_MONTH, -1)
        }
        return n
    }

    private fun touchStreak(ctx: Context) {
        val s = prefs(ctx)
        val key = dayKey()
        if (s.getString("g_streak_day", "") == key) return
        s.edit().putString("g_streak_day", key).apply()
        val n = streak(ctx)
        recordBest(ctx, "streak", n)
        if (n > 1) emit("$n day streak!", false)
        if (n > 0 && n % 7 == 0) {
            award(ctx, 50)
            emit("$n days! +50 bonus", true)
        }
    }

    // ---------- hooks (called from Tasks.kt / MainActivity) ----------

    fun onTaskDone(ctx: Context, t: Task) {
        val s = prefs(ctx)
        val key = dayKey()
        // One reward per task per day so un-ticking and re-ticking can't farm XP.
        val set = HashSet(s.getStringSet("g_awarded", emptySet()) ?: emptySet())
        if (!set.add(t.id + "|" + key)) return
        set.removeAll { !it.endsWith("|$key") }
        s.edit().putStringSet("g_awarded", set).apply()

        val gain = 10 + t.priority * 5 + (if (t.subtasks.isNotEmpty()) 3 else 0)
        bump(ctx, "t", key, 1)
        addTotal(ctx, "tasks")
        CustomQuests.onProgress(ctx, CustomQuests.KIND_TASKS, 1)
        touchStreak(ctx)
        emit("+$gain xp · nice!", false)
        award(ctx, gain)
        if ((s.getString("g_boss_id", "") ?: "") == t.id) defeatBoss(ctx)
        refreshQuests(ctx)
        fx(ctx, 1)
    }

    fun onFocusDone(ctx: Context, minutes: Int) {
        if (minutes <= 0) return
        val s = prefs(ctx)
        bump(ctx, "f", dayKey(), minutes)
        recordBest(ctx, "focus", minutes)
        CustomQuests.onProgress(ctx, CustomQuests.KIND_FOCUS, minutes)
        s.edit().putInt("g_focus_total", s.getInt("g_focus_total", 0) + minutes).apply()
        touchStreak(ctx)
        award(ctx, minutes)
        hitBoss(ctx, minutes)
        refreshQuests(ctx)
        fx(ctx, 1)
    }

    /** Called about every second from MainActivity; does real work at most every 30 s. */
    fun tick(ctx: Context) {
        val now = System.currentTimeMillis()
        if (now - lastTick < 30_000L) return
        lastTick = now
        refreshQuests(ctx)

        val c = Calendar.getInstance()
        if (c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY && c.get(Calendar.HOUR_OF_DAY) >= 20) {
            val s = prefs(ctx)
            val key = dayKey()
            if (s.getString("g_review_done", "") != key) {
                s.edit().putString("g_review_done", key).putBoolean("g_review_pending", true).apply()
                notifyReview(ctx, reviewText(ctx))
                emit("your weekly review is ready", false)
            }
        }
        // Streak saver: late evening, nothing done yet today, and a streak worth protecting.
        if (c.get(Calendar.HOUR_OF_DAY) >= 20 && !activeOn(ctx, c)) {
            val s = prefs(ctx)
            val key = dayKey()
            if (s.getString("g_warn_day", "") != key) {
                val n = streak(ctx)
                if (n >= 3) {
                    s.edit().putString("g_warn_day", key).apply()
                    emit("your $n-day streak ends at midnight. one task or 10 min focus saves it", false)
                }
            }
        }
    }

    // ---------- quests ----------

    fun quests(ctx: Context): List<QuestState> {
        val s = prefs(ctx)
        val key = dayKey()
        val rnd = Random(key.toLong())
        val kinds = (0..4).toMutableList()
        kinds.shuffle(rnd)
        val claimed = claimedSet(s, key)
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val out = mutableListOf<QuestState>()

        kinds.take(3).forEachIndexed { i, kind ->
            val q = when (kind) {
                0 -> {
                    val target = 2 + rnd.nextInt(3)
                    val p = stat(ctx, "t", key)
                    QuestState(i, kind, "Finish $target tasks", target, p, p >= target, false)
                }
                1 -> {
                    val target = listOf(25, 50, 75)[rnd.nextInt(3)]
                    val p = stat(ctx, "f", key)
                    QuestState(i, kind, "Focus for $target min", target, p, p >= target, false)
                }
                2 -> {
                    val target = listOf(60, 80, 100)[rnd.nextInt(3)]
                    val u = unlocksToday(ctx)
                    QuestState(i, kind, "Under $target unlocks by 8 pm", target, u, hour >= 20 && u < target, u >= target)
                }
                3 -> {
                    val now = System.currentTimeMillis()
                    val has = TaskStore.all().any { t ->
                        val due = t.due
                        due != null && !t.done && Dates.dayDiff(due) == 1 &&
                            Dates.dayStart(t.created) == Dates.dayStart(now)
                    }
                    QuestState(i, kind, "Plan tomorrow: add a task for it", 1, if (has) 1 else 0, has, false)
                }
                else -> {
                    val p = stat(ctx, "d", key)
                    QuestState(i, kind, "Brain-dump 3 thoughts", 3, p, p >= 3, false)
                }
            }
            out.add(if (claimed.contains(i) && !q.done) q.copy(done = true) else q)
        }
        return out
    }

    private fun claimedSet(s: SharedPreferences, key: String): Set<Int> =
        (s.getString("g_qc_$key", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }.toSet()

    fun refreshQuests(ctx: Context) {
        val s = prefs(ctx)
        val key = dayKey()
        val claimed = claimedSet(s, key).toMutableSet()
        val fresh = quests(ctx).filter { it.done && !claimed.contains(it.index) }
        if (fresh.isEmpty()) return
        fresh.forEach { claimed.add(it.index) }
        s.edit().putString("g_qc_$key", claimed.joinToString(",")).apply()
        for (q in fresh) {
            bump(ctx, "q", key, 1)
            addTotal(ctx, "quests")
            award(ctx, 30)
            emit("quest done: ${q.title} +30", false)
        }
        if (claimed.size >= 3 && !s.getBoolean("g_qall_$key", false)) {
            s.edit().putBoolean("g_qall_$key", true).apply()
            award(ctx, 50)
            emit("all quests cleared! +50", true)
            fx(ctx, 2)
        } else {
            fx(ctx, 1)
        }
    }

    // ---------- boss ----------

    fun bossHpFor(t: Task): Int = (60 + 30 * t.priority + 20 * t.subtasks.size).coerceAtMost(300)

    fun bossActive(ctx: Context): Boolean {
        val s = prefs(ctx)
        val id = s.getString("g_boss_id", "") ?: ""
        if (id.isEmpty()) return false
        val t = TaskStore.get(id)
        if (t == null || t.done) {
            clearBoss(s)
            return false
        }
        return true
    }

    fun bossTitle(ctx: Context): String = prefs(ctx).getString("g_boss_title", "") ?: ""
    fun bossArt(ctx: Context): String {
        val v = prefs(ctx).getString("g_boss_emoji", "") ?: ""
        return if (v.startsWith("boss_")) v else BOSSES[0]
    }
    fun bossHp(ctx: Context): Int = prefs(ctx).getInt("g_boss_hp", 0)
    fun bossMax(ctx: Context): Int = prefs(ctx).getInt("g_boss_max", 1)

    private fun clearBoss(s: SharedPreferences) {
        s.edit().remove("g_boss_id").remove("g_boss_title").remove("g_boss_hp")
            .remove("g_boss_max").remove("g_boss_emoji").apply()
    }

    fun startBoss(ctx: Context, t: Task) {
        val hp = bossHpFor(t)
        val emoji = BOSSES[(t.title.hashCode() and 0x7fffffff) % BOSSES.size]
        prefs(ctx).edit()
            .putString("g_boss_id", t.id)
            .putString("g_boss_title", t.title)
            .putInt("g_boss_hp", hp)
            .putInt("g_boss_max", hp)
            .putString("g_boss_emoji", emoji)
            .apply()
        emit("a wild boss appeared!", false)
        fx(ctx, 1)
    }

    fun abandonBoss(ctx: Context) {
        clearBoss(prefs(ctx))
    }

    private fun hitBoss(ctx: Context, minutes: Int) {
        if (!bossActive(ctx)) return
        val s = prefs(ctx)
        val crit = Random().nextInt(100) < 15
        val dmg = if (crit) minutes * 2 else minutes
        addTotal(ctx, "boss_dmg", dmg)
        val hp = s.getInt("g_boss_hp", 0) - dmg
        if (hp <= 0) {
            defeatBoss(ctx)
        } else {
            s.edit().putInt("g_boss_hp", hp).apply()
            emit((if (crit) "CRIT! " else "") + "-$dmg hp · $hp left", crit)
        }
    }

    private fun defeatBoss(ctx: Context) {
        val s = prefs(ctx)
        val title = s.getString("g_boss_title", "") ?: ""
        val bonus = 40 + s.getInt("g_boss_max", 60) / 2
        clearBoss(s)
        s.edit().putInt("g_boss_wins", s.getInt("g_boss_wins", 0) + 1).apply()
        emit("$title defeated! +$bonus", true)
        award(ctx, bonus)
        fx(ctx, 2)
    }

    // ---------- shop / room ----------

    fun owned(ctx: Context): Set<String> = prefs(ctx).getStringSet("g_owned", emptySet()) ?: emptySet()
    fun equipped(ctx: Context, slot: String): String = prefs(ctx).getString("g_eq_$slot", "") ?: ""
    fun itemById(id: String): ShopItem? = SHOP.firstOrNull { it.id == id }

    fun buy(ctx: Context, item: ShopItem): Boolean {
        val have = HashSet(owned(ctx))
        val bal = spirit(ctx)
        if (have.contains(item.id) || bal < item.cost) return false
        have.add(item.id)
        prefs(ctx).edit()
            .putStringSet("g_owned", have)
            .putInt("g_sp", bal - item.cost)
            .putString("g_eq_${item.slot}", item.id)
            .apply()
        fx(ctx, 1)
        return true
    }

    fun equip(ctx: Context, item: ShopItem) {
        prefs(ctx).edit().putString("g_eq_${item.slot}", item.id).apply()
    }

    fun unequip(ctx: Context, slot: String) {
        prefs(ctx).edit().putString("g_eq_$slot", "").apply()
    }

    // ---------- stats ----------

    fun screenMs(ctx: Context, daysAgo: Int): Long {
        if (!ScreenTime.hasAccess(ctx)) return 0L
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_MONTH, -daysAgo)
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        val start = c.timeInMillis
        val end = if (daysAgo == 0) System.currentTimeMillis() else start + Dates.DAY
        val stats = usm.queryAndAggregateUsageStats(start, end)
        return stats.filter { it.key != ctx.packageName }.values.sumOf { it.totalTimeInForeground }
    }

    // ---------- weekly review ----------

    fun week(ctx: Context, offset: Int): WeekStats {
        var t = 0
        var f = 0
        var x = 0
        var q = 0
        var active = 0
        var best = 0
        var bestKey = ""
        for (i in 0..6) {
            val k = keyAgo(offset + i)
            val dt = stat(ctx, "t", k)
            val df = stat(ctx, "f", k)
            t += dt
            f += df
            x += stat(ctx, "x", k)
            q += stat(ctx, "q", k)
            if (dt + df > 0) active++
            val score = dt * 10 + df
            if (score > best) {
                best = score
                bestKey = k
            }
        }
        val name = if (bestKey.isEmpty()) "-" else
            SimpleDateFormat("EEEE", Locale.getDefault()).format(dayFmt.parse(bestKey) ?: Date())
        return WeekStats(t, f, x, q, active, name)
    }

    fun reviewText(ctx: Context): String {
        val cur = week(ctx, 0)
        val prev = week(ctx, 7)
        fun delta(a: Int, b: Int): String = when {
            a == 0 && b == 0 -> ""
            b == 0 -> " (new!)"
            a >= b -> " (+${(a - b) * 100 / b}%)"
            else -> " (${(a - b) * 100 / b}%)"
        }
        val comment = when {
            cur.tasks == 0 && cur.focus == 0 -> "boo... quiet week. fresh start tomorrow?"
            cur.activeDays >= 6 -> "6+ active days. unstoppable."
            cur.tasks > prev.tasks -> "more than last week. proud of you."
            else -> "solid week. one focus session tomorrow?"
        }
        return "Tasks done: ${cur.tasks}${delta(cur.tasks, prev.tasks)}\n" +
            "Focus: ${cur.focus} min${delta(cur.focus, prev.focus)}\n" +
            "XP earned: ${cur.xp}\n" +
            "Quests cleared: ${cur.quests}\n" +
            "Active days: ${cur.activeDays}/7\n" +
            "Best day: ${cur.bestDay}\n" +
            "Streak: ${streak(ctx)} days\n" +
            "Bosses beaten: ${bossWins(ctx)}\n\n" + comment
    }

    fun reviewPending(ctx: Context): Boolean = prefs(ctx).getBoolean("g_review_pending", false)

    fun showReview(act: Activity) {
        prefs(act).edit().putBoolean("g_review_pending", false).apply()
        val d = act.resources.displayMetrics.density
        val tv = TextView(act).apply {
            text = reviewText(act)
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            setPadding((22 * d).toInt(), (14 * d).toInt(), (22 * d).toInt(), 0)
        }
        AlertDialog.Builder(act, GAME_DIALOG)
            .setTitle("Boo's weekly review")
            .setView(tv)
            .setPositiveButton("Nice", null)
            .show()
    }

    private fun notifyReview(ctx: Context, text: String) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel("boo", "Boo", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val open = PendingIntent.getActivity(
                ctx, 9001,
                Intent(ctx, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = Notification.Builder(ctx, "boo")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Boo's weekly review")
                .setContentText(text.lineSequence().first())
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            nm.notify(9001, n)
        } catch (_: Exception) {
        }
    }

    // ---------- brain dump ----------

    fun brainDump(act: Activity, onDone: () -> Unit = {}) {
        val d = act.resources.displayMetrics.density
        val input = EditText(act).apply {
            hint = "One thought per line\n(dates work: call mom tomorrow 5pm)"
            setHintTextColor(Color.rgb(140, 153, 170))
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.MONOSPACE
            minLines = 4
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding((16 * d).toInt(), (12 * d).toInt(), (16 * d).toInt(), (12 * d).toInt())
        }
        AlertDialog.Builder(act, GAME_DIALOG)
            .setTitle("Brain dump")
            .setView(input)
            .setPositiveButton("Dump it") { _, _ ->
                val lines = input.text.toString().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
                if (lines.isNotEmpty()) {
                    lines.forEach { TaskStore.add(TaskParser.parse(it)) }
                    bump(act, "d", dayKey(), lines.size)
                    emit("${lines.size} thoughts out of your head", false)
                    award(act, 3 * lines.size)
                    refreshQuests(act)
                    fx(act, 1)
                    onDone()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- sound & haptics ----------

    fun fxOn(ctx: Context): Boolean = prefs(ctx).getBoolean("g_fx", true)

    fun setFx(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("g_fx", on).apply()
    }

    /** 1 = small tick, 2 = big celebration. Needs the VIBRATE permission for haptics; fails silently without it. */
    @Suppress("DEPRECATION")
    fun fx(ctx: Context, strength: Int) {
        if (!fxOn(ctx)) return
        try {
            val vib = ctx.getSystemService(Vibrator::class.java)
            if (vib != null && vib.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) {
                    val effect = if (strength >= 2)
                        VibrationEffect.createWaveform(longArrayOf(0, 40, 60, 40, 60, 90), -1)
                    else VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE)
                    vib.vibrate(effect)
                } else {
                    if (strength >= 2) vib.vibrate(longArrayOf(0, 40, 60, 40, 60, 90), -1) else vib.vibrate(25)
                }
            }
        } catch (_: Exception) {
        }
        try {
            val focusing = prefs(ctx).getLong("focus_end", 0L) > System.currentTimeMillis()
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (!focusing && am.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 50)
                tg.startTone(
                    if (strength >= 2) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP,
                    if (strength >= 2) 250 else 120
                )
                Handler(Looper.getMainLooper()).postDelayed({ tg.release() }, 500L)
            }
        } catch (_: Exception) {
        }
    }
}

// ---------------------------------------------------------------
// Small custom views
// ---------------------------------------------------------------

class GameBar(ctx: Context, private val fg: Int, private val bg: Int) : View(ctx) {
    var frac: Float = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        p.color = bg
        c.drawRoundRect(0f, 0f, w, h, r, r, p)
        if (frac > 0f) {
            p.color = fg
            c.drawRoundRect(0f, 0f, maxOf(w * frac, h), h, r, r, p)
        }
    }
}

class GameChart(
    ctx: Context,
    private val values: List<Float>,
    private val labels: List<String>,
    private val color: Int
) : View(ctx) {
    private val dens = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.MONOSPACE
    }

    private fun fmt(v: Float): String =
        if (v % 1f == 0f) v.toInt().toString() else String.format(Locale.US, "%.1f", v)

    override fun onDraw(c: Canvas) {
        val n = values.size
        if (n == 0) return
        val max = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
        val w = width.toFloat()
        val h = height.toFloat()
        val labelH = dens * 16f
        val topPad = dens * 14f
        val slot = w / n
        val bw = slot * 0.55f
        val usable = h - labelH - topPad
        t.textSize = dens * 9f
        for (i in 0 until n) {
            val bh = usable * values[i] / max
            val l = i * slot + (slot - bw) / 2f
            val bottom = h - labelH
            val top = bottom - maxOf(bh, dens * 2f)
            p.color = if (values[i] > 0f) color else Color.argb(60, 140, 153, 170)
            c.drawRoundRect(l, top, l + bw, bottom, dens * 3f, dens * 3f, p)
            if (values[i] > 0f) {
                t.color = Color.WHITE
                c.drawText(fmt(values[i]), l + bw / 2f, top - dens * 3f, t)
            }
            t.color = Color.rgb(140, 153, 170)
            c.drawText(labels[i], l + bw / 2f, h - dens * 3f, t)
        }
    }
}

/** 12 weeks x 7 days. levels: index = column * 7 + row, value -1 = future, 0..4 = intensity. */
class GameHeat(ctx: Context, private val levels: IntArray, private val accent: Int) : View(ctx) {
    private val dens = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (w / 12f * 7f).toInt())
    }

    override fun onDraw(c: Canvas) {
        val cell = width / 12f
        val gap = dens * 2f
        val alphas = intArrayOf(90, 150, 210, 255)
        for (i in levels.indices) {
            val lv = levels[i]
            if (lv < 0) continue
            val col = i / 7
            val row = i % 7
            p.color = if (lv == 0) Color.rgb(24, 36, 46)
            else Color.argb(alphas[lv - 1], Color.red(accent), Color.green(accent), Color.blue(accent))
            val l = col * cell + gap / 2f
            val t = row * cell + gap / 2f
            c.drawRoundRect(l, t, l + cell - gap, t + cell - gap, dens * 3f, dens * 3f, p)
        }
    }
}

/**
 * Boo's cabin: wooden walls, a window that follows the real time of day, string lights,
 * a plank floor with a rug, a glowing Boo with sparkles, and whatever is equipped in each slot.
 */
class GameRoomView(ctx: Context) : View(ctx) {
    private val dens = ctx.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private val clip = Path()
    private var items: Map<String, String> = emptyMap()
    private var scale = 1f
    private var trim = Color.rgb(105, 220, 195)
    private var stage = 0

    private var wallShader: Shader? = null
    private var floorShader: Shader? = null
    private var skyShader: Shader? = null
    private var vigTop: Shader? = null
    private var vigBot: Shader? = null
    private var skyBand = -1
    private var bandAt = 0L
    private val starX = FloatArray(16)
    private val starY = FloatArray(16)
    private var winL = 0f
    private var winT = 0f
    private var winR = 0f
    private var winB = 0f
    private val bulbColors = intArrayOf(
        Color.rgb(255, 214, 120), Color.rgb(255, 130, 160), Color.rgb(120, 200, 255), Color.rgb(160, 255, 190)
    )

    fun setState(i: Map<String, String>, s: Float, accent: Int, st: Int = 0) {
        items = i
        scale = s
        trim = accent
        stage = st
        buildShaders()
        invalidate()
    }

    private fun mix(a: Int, b: Int, f: Float): Int = Color.rgb(
        (Color.red(a) * (1 - f) + Color.red(b) * f).toInt(),
        (Color.green(a) * (1 - f) + Color.green(b) * f).toInt(),
        (Color.blue(a) * (1 - f) + Color.blue(b) * f).toInt()
    )

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val wf = w.toFloat()
        val hf = h.toFloat()
        winL = wf * 0.09f
        winR = wf * 0.37f
        winT = hf * 0.17f
        winB = hf * 0.53f
        val rnd = Random(7)
        for (i in starX.indices) {
            starX[i] = rnd.nextFloat()
            starY[i] = rnd.nextFloat()
        }
        clip.reset()
        clip.addRoundRect(RectF(0f, 0f, wf, hf), dens * 16f, dens * 16f, Path.Direction.CW)
        buildShaders()
    }

    private fun buildShaders() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val floorY = h * 0.68f
        val ink = Color.rgb(14, 20, 27)
        wallShader = LinearGradient(0f, 0f, 0f, floorY, mix(ink, trim, 0.07f), mix(Color.rgb(36, 54, 72), trim, 0.1f), Shader.TileMode.CLAMP)
        floorShader = LinearGradient(0f, floorY, 0f, h, Color.rgb(66, 47, 36), Color.rgb(34, 24, 18), Shader.TileMode.CLAMP)
        vigTop = LinearGradient(0f, 0f, 0f, h * 0.3f, Color.argb(110, 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        vigBot = LinearGradient(0f, h * 0.7f, 0f, h, Color.TRANSPARENT, Color.argb(120, 0, 0, 0), Shader.TileMode.CLAMP)
        buildSky()
    }

    private fun buildSky() {
        if (winB <= winT) return
        val (top, bot) = when (skyBand) {
            0 -> Color.rgb(8, 16, 40) to Color.rgb(28, 43, 90)
            1 -> Color.rgb(59, 74, 140) to Color.rgb(255, 160, 107)
            else -> Color.rgb(79, 163, 232) to Color.rgb(191, 227, 250)
        }
        skyShader = LinearGradient(0f, winT, 0f, winB, top, bot, Shader.TileMode.CLAMP)
    }

    /** Re-checks the real hour about once a second. */
    private fun refreshSky(t: Long) {
        if (t - bandAt < 1000L && skyBand >= 0) return
        bandAt = t
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val band = when (hr) {
            in 6..7, in 17..18 -> 1
            in 8..16 -> 2
            else -> 0
        }
        if (band != skyBand) {
            skyBand = band
            buildSky()
        }
    }

    private fun softShadow(c: Canvas, cx: Float, cy: Float, rx: Float) {
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = Color.argb(80, 0, 0, 0)
        c.drawOval(cx - rx, cy - rx * 0.28f, cx + rx, cy + rx * 0.28f, paint)
    }

    private fun glow(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, base: Int) {
        paint.style = Paint.Style.FILL
        paint.shader = null
        for (k in 3 downTo 1) {
            paint.color = Color.argb(base, Color.red(color), Color.green(color), Color.blue(color))
            c.drawCircle(cx, cy, r * (0.45f + 0.28f * k), paint)
        }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val t = SystemClock.uptimeMillis()
        refreshSky(t)
        val floorY = h * 0.68f

        c.save()
        c.clipPath(clip)
        paint.style = Paint.Style.FILL

        // wall + plank seams
        paint.shader = wallShader
        c.drawRect(0f, 0f, w, floorY, paint)
        paint.shader = null
        paint.color = Color.argb(28, 0, 0, 0)
        paint.strokeWidth = dens
        val step = w / 14f
        var x = step
        while (x < w) {
            c.drawLine(x, 0f, x, floorY, paint)
            x += step
        }

        drawWindow(c, t)
        drawFloor(c, w, h, floorY)
        drawLights(c, t, w, h)
        drawItems(c, t, w, h, floorY)
        drawBoo(c, t, w, h)

        paint.style = Paint.Style.FILL
        paint.shader = vigTop
        c.drawRect(0f, 0f, w, h * 0.3f, paint)
        paint.shader = vigBot
        c.drawRect(0f, h * 0.7f, w, h, paint)
        paint.shader = null
        c.restore()

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dens * 1.5f
        paint.color = Color.argb(90, Color.red(trim), Color.green(trim), Color.blue(trim))
        rect.set(dens * 0.75f, dens * 0.75f, w - dens * 0.75f, h - dens * 0.75f)
        c.drawRoundRect(rect, dens * 16f, dens * 16f, paint)
        paint.style = Paint.Style.FILL

        postInvalidateOnAnimation() // only runs while the view is actually drawn
    }

    private fun drawWindow(c: Canvas, t: Long) {
        val l = winL
        val tp = winT
        val r = winR
        val b = winB
        val ww = r - l
        val wh = b - tp
        val pad = dens * 4f
        val wood = Color.rgb(84, 58, 40)

        paint.color = wood
        rect.set(l - pad, tp - pad, r + pad, b + pad)
        c.drawRoundRect(rect, dens * 4f, dens * 4f, paint)

        c.save()
        rect.set(l, tp, r, b)
        c.clipRect(rect)
        paint.shader = skyShader
        c.drawRect(rect, paint)
        paint.shader = null
        when (skyBand) {
            0 -> {
                for (i in starX.indices) {
                    val a = (150 + 100 * Math.sin(t / 600.0 + i)).toInt().coerceIn(40, 255)
                    paint.color = Color.argb(a, 255, 255, 255)
                    c.drawCircle(l + starX[i] * ww, tp + starY[i] * wh * 0.8f, dens * (0.7f + (i % 3) * 0.3f), paint)
                }
                paint.color = Color.rgb(240, 238, 215)
                c.drawCircle(l + ww * 0.72f, tp + wh * 0.3f, ww * 0.11f, paint)
                paint.color = Color.argb(45, 150, 150, 130)
                c.drawCircle(l + ww * 0.69f, tp + wh * 0.27f, ww * 0.03f, paint)
                c.drawCircle(l + ww * 0.75f, tp + wh * 0.33f, ww * 0.02f, paint)
            }
            1 -> {
                paint.color = Color.argb(70, 255, 200, 120)
                c.drawCircle(l + ww * 0.5f, tp + wh * 0.84f, ww * 0.26f, paint)
                paint.color = Color.rgb(255, 205, 130)
                c.drawCircle(l + ww * 0.5f, tp + wh * 0.84f, ww * 0.16f, paint)
            }
            else -> {
                paint.color = Color.argb(60, 255, 240, 160)
                c.drawCircle(l + ww * 0.72f, tp + wh * 0.28f, ww * 0.2f, paint)
                paint.color = Color.rgb(255, 232, 140)
                c.drawCircle(l + ww * 0.72f, tp + wh * 0.28f, ww * 0.1f, paint)
                paint.color = Color.argb(215, 255, 255, 255)
                for (k in 0..1) {
                    val cw = ww * 0.5f
                    val cx = l + ((t * 0.012f * (k + 1) + k * ww * 0.7f) % (ww + cw)) - cw / 2f
                    val cy = tp + wh * (0.3f + 0.28f * k)
                    c.drawOval(cx - cw / 2f, cy - dens * 5f, cx + cw / 2f, cy + dens * 5f, paint)
                    c.drawOval(cx - cw * 0.25f, cy - dens * 9f, cx + cw * 0.15f, cy, paint)
                }
            }
        }
        c.restore()

        paint.color = wood
        paint.strokeWidth = dens * 2.5f
        c.drawLine((l + r) / 2f, tp, (l + r) / 2f, b, paint)
        c.drawLine(l, (tp + b) / 2f, r, (tp + b) / 2f, paint)
        paint.color = Color.rgb(104, 74, 52)
        c.drawRoundRect(l - pad * 1.6f, b + pad * 0.6f, r + pad * 1.6f, b + pad * 1.9f, dens * 2f, dens * 2f, paint)
    }

    private fun drawFloor(c: Canvas, w: Float, h: Float, floorY: Float) {
        paint.style = Paint.Style.FILL
        paint.shader = floorShader
        c.drawRect(0f, floorY, w, h, paint)
        paint.shader = null

        val rows = 6
        paint.strokeWidth = dens
        paint.color = Color.argb(70, 0, 0, 0)
        fun rowY(k: Int): Float = floorY + (h - floorY) * Math.pow(k.toDouble() / rows, 1.3).toFloat()
        for (k in 1..rows) c.drawLine(0f, rowY(k), w, rowY(k), paint)
        val seam = w / 5f
        for (k in 0 until rows) {
            var sx = (k % 2) * seam * 0.5f
            while (sx < w) {
                c.drawLine(sx, rowY(k), sx, rowY(k + 1), paint)
                sx += seam
            }
        }

        // light from the window falling on the floor
        val a = when (skyBand) {
            0 -> Color.argb(26, 120, 150, 255)
            1 -> Color.argb(30, 255, 170, 110)
            else -> Color.argb(32, 255, 240, 200)
        }
        path.reset()
        path.moveTo(winL, floorY)
        path.lineTo(winR, floorY)
        path.lineTo(winR + w * 0.14f, h)
        path.lineTo(winL + w * 0.14f, h)
        path.close()
        paint.color = a
        c.drawPath(path, paint)

        // skirting board
        paint.color = Color.rgb(78, 56, 40)
        c.drawRect(0f, floorY - dens * 4f, w, floorY, paint)
        paint.color = Color.argb(110, Color.red(trim), Color.green(trim), Color.blue(trim))
        c.drawRect(0f, floorY - dens * 1.5f, w, floorY, paint)

        // rug
        paint.color = mix(trim, Color.rgb(20, 24, 30), 0.62f)
        rect.set(w * 0.17f, h * 0.79f, w * 0.83f, h * 0.975f)
        c.drawOval(rect, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dens * 2f
        paint.color = Color.argb(140, Color.red(trim), Color.green(trim), Color.blue(trim))
        rect.inset(dens * 9f, dens * 4f)
        c.drawOval(rect, paint)
        paint.style = Paint.Style.FILL
    }

    /** Two sagging strings of twinkling bulbs along the ceiling beam. */
    private fun drawLights(c: Canvas, t: Long, w: Float, h: Float) {
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(12, 18, 24)
        c.drawRect(0f, 0f, w, h * 0.055f, paint)
        paint.color = Color.argb(70, Color.red(trim), Color.green(trim), Color.blue(trim))
        c.drawRect(0f, h * 0.055f, w, h * 0.055f + dens * 1.5f, paint)

        val y0 = h * 0.06f
        val segs = arrayOf(
            floatArrayOf(0f, y0, w * 0.25f, y0 + h * 0.11f, w * 0.5f, y0 + h * 0.02f),
            floatArrayOf(w * 0.5f, y0 + h * 0.02f, w * 0.75f, y0 + h * 0.12f, w, y0 + h * 0.03f)
        )
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dens * 1.2f
        paint.color = Color.argb(170, 20, 26, 34)
        for (s in segs) {
            path.reset()
            path.moveTo(s[0], s[1])
            path.quadTo(s[2], s[3], s[4], s[5])
            c.drawPath(path, paint)
        }
        paint.style = Paint.Style.FILL
        var idx = 0
        for (s in segs) {
            for (k in 0 until 6) {
                val u = (k + 0.5f) / 6f
                val m = 1f - u
                val px = m * m * s[0] + 2f * m * u * s[2] + u * u * s[4]
                val py = m * m * s[1] + 2f * m * u * s[3] + u * u * s[5] + dens * 3f
                val col = bulbColors[idx % bulbColors.size]
                val pulse = (0.6 + 0.4 * Math.sin(t / 500.0 + idx * 1.3)).toFloat()
                paint.color = Color.argb((60 * pulse).toInt(), Color.red(col), Color.green(col), Color.blue(col))
                c.drawCircle(px, py, dens * 6f, paint)
                paint.color = Color.argb((140 + 115 * pulse).toInt(), Color.red(col), Color.green(col), Color.blue(col))
                c.drawCircle(px, py, dens * 2.4f, paint)
                idx++
            }
        }
    }

    private fun drawItems(c: Canvas, t: Long, w: Float, h: Float, floorY: Float) {
        val ground = floorY + h * 0.09f
        items["wall"]?.let {
            GameArt.draw(c, it, w * 0.68f, h * 0.33f, h * 0.3f, t, trim)
        }
        items["left"]?.let {
            val s = h * 0.3f
            val cx = w * 0.13f
            if (it == "left_candle") {
                val flick = (0.8 + 0.2 * Math.sin(t / 130.0)).toFloat()
                glow(c, cx, ground - s * 0.5f, h * 0.26f * flick, Color.rgb(255, 190, 90), 20)
            }
            softShadow(c, cx, ground, s * 0.34f)
            GameArt.draw(c, it, cx, ground - s * 0.42f, s, t, trim)
        }
        items["right"]?.let {
            val s = h * 0.4f
            val cx = w * 0.84f
            softShadow(c, cx, ground, s * 0.4f)
            GameArt.draw(c, it, cx, ground - s * 0.42f, s, t, trim)
        }
        items["front"]?.let {
            val s = h * 0.26f
            val cx = w * 0.75f
            val g = h * 0.93f
            softShadow(c, cx, g, s * 0.34f)
            GameArt.draw(c, it, cx, g - s * 0.42f, s, t, trim)
        }
    }

    private fun drawBoo(c: Canvas, t: Long, w: Float, h: Float) {
        val box = h * 0.44f * scale
        val bobS = Math.sin(t / 450.0).toFloat()
        val cx = w * 0.5f
        val bodyCy = h * 0.6f + bobS * dens * 3f
        val cy = bodyCy - box * 0.06f

        glow(c, cx, bodyCy, box * 0.5f, trim, 16)
        paint.style = Paint.Style.FILL
        paint.shader = null

        // sparkles drifting up around Boo
        for (i in 0 until 9) {
            val life = ((t * 0.00035 + i * 0.113) % 1.0).toFloat()
            val px = cx + Math.sin(i * 2.1 + t / 900.0).toFloat() * w * 0.22f * (0.4f + (i % 3) * 0.3f)
            val py = h * 0.82f - life * h * 0.55f
            val a = ((1f - life) * (life * 4f).coerceAtMost(1f) * 230f).toInt()
            paint.color = Color.argb(a, Color.red(trim), Color.green(trim), Color.blue(trim))
            c.drawCircle(px, py, dens * (1.2f + (i % 3)), paint)
        }

        softShadow(c, cx, h * 0.87f, box * (0.28f - bobS * 0.02f))
        GameArt.draw(c, "boo", cx, cy, box, t, trim, stage)

        items["hat"]?.let {
            val hs = box * 0.7f
            val headTop = cy - box * 0.5f + box * 0.2f // Boo's head starts at y = 20 of 100
            val hy = headTop + box * 0.03f - hs * 0.42f
            c.save()
            c.rotate(Math.sin(t / 700.0).toFloat() * 4f, cx, headTop)
            GameArt.draw(c, it, cx, hy, hs, t, trim)
            c.restore()
        }
    }
}

// ---------------------------------------------------------------
// The panel
// ---------------------------------------------------------------

class GamePanel(private val act: Activity) {

    private val prefs = act.getSharedPreferences("astral", Context.MODE_PRIVATE)
    private val d = act.resources.displayMetrics.density
    private val mono = Typeface.MONOSPACE
    private val muted: Int get() = Design.of(prefs).muted
    private val danger: Int get() = Design.of(prefs).danger
    private val gold: Int get() = Design.of(prefs).gold
    private val cardBg: Int get() = Design.of(prefs).card
    private val panelBg: Int get() = Design.of(prefs).panel
    private val mint: Int get() = Theme.accent(prefs)
    private val mintDim: Int get() = Theme.dim(prefs)

    val view: LinearLayout
    var isOpen = false
        private set
    /** MainActivity sets this to start a focus session when the user taps "Start focus". */
    var onStartFocus: (() -> Unit)? = null

    private var tab = 0
    private val tabNames = listOf("Quests", "Boss", "Cabin", "Stats")
    private val summaryBox = LinearLayout(act)
    private val tabRow = LinearLayout(act)
    private val body = LinearLayout(act)

    init {
        TaskStore.ensureLoaded(act)
        TaskStore.addListener { if (isOpen) refresh() }

        view = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Design.of(prefs).shell, 24)
            setPadding(dp(12), dp(12), dp(12), dp(8))
            elevation = dp(30).toFloat()
            visibility = View.GONE
        }

        val header = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            TextView(act).apply {
                text = "BOO QUEST"
                textSize = 12f
                letterSpacing = 0.15f
                setTextColor(mint)
                typeface = mono
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        header.addView(btn("✎") { Game.brainDump(act) { refresh() } }, LinearLayout.LayoutParams(dp(34), dp(34)))
        header.addView(btn("✕") { hide() }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { leftMargin = dp(6) })
        view.addView(header)

        summaryBox.orientation = LinearLayout.VERTICAL
        view.addView(summaryBox, lp(dp(10)))

        tabRow.orientation = LinearLayout.HORIZONTAL
        val tabScroll = HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabRow)
        }
        view.addView(tabScroll, lp(dp(8)))

        body.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(body)
        }
        view.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(6) })

        refresh()
    }

    // ---------------- show / hide ----------------

    fun show() {
        if (isOpen) return
        isOpen = true
        view.visibility = View.VISIBLE
        view.alpha = 0f
        view.translationY = dp(30).toFloat()
        view.animate().alpha(1f).translationY(0f).setDuration(200).start()
        Game.refreshQuests(act)
        refresh()
        if (Game.reviewPending(act)) Game.showReview(act)
    }

    /** Jumps straight to a tab (0 Quests, 1 Boss, 2 Cabin, 3 Stats); -1 keeps the current one. */
    fun openTab(t: Int) {
        if (t in 0..3) tab = t
        if (isOpen) refresh() else show()
    }

    fun isOnTab(t: Int): Boolean = isOpen && tab == t

    fun hide() {
        if (!isOpen) return
        isOpen = false
        view.animate().alpha(0f).translationY(dp(30).toFloat()).setDuration(160)
            .withEndAction { view.visibility = View.GONE; view.alpha = 1f; view.translationY = 0f }
            .start()
    }

    // ---------------- helpers ----------------

    private fun dp(v: Int): Int = (v * d).toInt()
    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = top }

    private fun rounded(color: Int, r: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
    }

    private fun btn(label: String, onTap: () -> Unit): TextView = TextView(act).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(mint)
        background = rounded(panelBg, 10)
        setOnClickListener { onTap() }
    }

    private fun caption(label: String): TextView = TextView(act).apply {
        text = label
        textSize = 9f
        letterSpacing = 0.12f
        typeface = mono
        setTextColor(muted)
    }

    private fun note(label: String): TextView = TextView(act).apply {
        text = label
        textSize = 10f
        typeface = mono
        setTextColor(muted)
    }

    private fun label(text: String, size: Float, color: Int = Color.WHITE): TextView = TextView(act).apply {
        this.text = text
        textSize = size
        typeface = mono
        setTextColor(color)
    }

    private fun card(): LinearLayout = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(cardBg, 12)
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }

    private fun action(text: String, color: Int = Color.WHITE, onTap: () -> Unit): TextView = TextView(act).apply {
        this.text = text
        textSize = 12f
        typeface = mono
        setTextColor(color)
        gravity = Gravity.CENTER
        background = rounded(cardBg, 10)
        setPadding(dp(12), dp(11), dp(12), dp(11))
        setOnClickListener { onTap() }
    }

    private fun chip(text: String, selected: Boolean, onTap: () -> Unit): TextView = TextView(act).apply {
        this.text = text
        textSize = 11f
        typeface = mono
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = rounded(if (selected) mintDim else panelBg, 14)
        setTextColor(if (selected) mint else muted)
        setOnClickListener { onTap() }
    }

    // ---------------- rendering ----------------

    fun refresh() {
        buildSummary()
        buildTabs()
        body.removeAllViews()
        when (tab) {
            0 -> questsTab()
            1 -> bossTab()
            2 -> roomTab()
            else -> statsTab()
        }
    }

    private fun buildSummary() {
        summaryBox.removeAllViews()
        summaryBox.background = rounded(cardBg, 14)
        summaryBox.setPadding(dp(12), dp(10), dp(12), dp(10))

        val xp = Game.xp(act)
        val lv = Game.levelOf(xp)
        val lo = Game.levelFloor(lv)
        val hi = Game.levelCeil(lv)

        val top = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(act).apply {
            text = "LV $lv"
            textSize = 22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(mint)
        })
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label("${Game.STAGE_NAMES[Game.stage(act)]} Boo", 12f))
        val stats = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        stats.addView(GameIcon(act, "flame", false), LinearLayout.LayoutParams(dp(14), dp(14)))
        stats.addView(label("${Game.streak(act)} day streak", 10f, muted),
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(4); rightMargin = dp(12) })
        stats.addView(GameIcon(act, "gem", false), LinearLayout.LayoutParams(dp(13), dp(13)))
        stats.addView(label("${Game.spirit(act)} spirit", 10f, muted),
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(4) })
        col.addView(stats, lp(dp(2)))
        top.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) })
        summaryBox.addView(top)

        val bar = GameBar(act, mint, panelBg)
        bar.frac = (xp - lo).toFloat() / (hi - lo).toFloat()
        summaryBox.addView(bar, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(8) })
        summaryBox.addView(label("$xp / $hi xp", 9f, muted), lp(dp(3)))
    }

    private fun buildTabs() {
        tabRow.removeAllViews()
        tabNames.forEachIndexed { i, n ->
            tabRow.addView(
                chip(n, tab == i) { tab = i; refresh() },
                LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) }
            )
        }
    }

    private fun customRow(q: CustomQuest): LinearLayout {
        val manual = q.kind == CustomQuests.KIND_MANUAL
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(cardBg, 12)
            setPadding(dp(10), dp(10), dp(6), dp(10))
        }
        row.addView(TextView(act).apply {
            text = if (q.done) "◉" else "○"
            textSize = 18f
            setTextColor(if (q.done) mint else muted)
            setPadding(0, 0, dp(10), 0)
            if (manual) setOnClickListener { CustomQuests.toggleManual(act, q.id); refresh() }
        })
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label(q.title, 12.5f, if (q.done) muted else Color.WHITE))
        val bar = GameBar(act, mint, panelBg)
        bar.frac = if (q.done) 1f else q.progress.toFloat() / q.target.toFloat()
        col.addView(bar, LinearLayout.LayoutParams(-1, dp(4)).apply { topMargin = dp(6) })
        val unit = when (q.kind) {
            CustomQuests.KIND_FOCUS -> "focus min"
            CustomQuests.KIND_TASKS -> "tasks"
            else -> ""
        }
        val prog = if (manual) (if (q.done) "done" else "tap to check off")
        else "${minOf(q.progress, q.target)}/${q.target} $unit"
        col.addView(label(prog + if (q.daily) " · daily" else " · once", 9.5f, muted), lp(dp(3)))
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label("✎", 15f, mint).apply {
            setPadding(dp(10), dp(4), dp(8), dp(4))
            setOnClickListener { CustomQuests.editor(act, q) { refresh() } }
        })
        return row
    }

    private fun pairRow(a: LinearLayout, b: LinearLayout) {
        val r = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        r.addView(a, LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
        body.addView(r, lp(dp(6)))
    }

    private fun lifetimeSection() {
        val days = Game.daysSinceBorn(act)
        val tasks = Game.total(act, "tasks")
        val perDay = String.format(Locale.getDefault(), "%.1f", tasks / days.toFloat())
        val focusHours = String.format(Locale.getDefault(), "%.1f h", Game.focusTotal(act) / 60f)

        body.addView(caption("BOO · LIFETIME"), lp(dp(14)))
        pairRow(
            tile("AGE", "$days day${if (days == 1) "" else "s"}"),
            tile("STAGE", Game.STAGE_NAMES[Game.stage(act)])
        )
        pairRow(
            tile("POKES", "${Game.total(act, "pokes")}"),
            tile("MOST UNLOCKS / DAY", "${Game.best(act, "unlocks")}")
        )
        pairRow(
            tile("BOSSES BEATEN", "${Game.bossWins(act)}"),
            tile("BOSS DAMAGE", "${Game.total(act, "boss_dmg")}")
        )
        pairRow(
            tile("ITEMS OWNED", "${Game.owned(act).size}/${Game.SHOP.size}"),
            tile("XP EARNED", "${Game.xp(act)}")
        )

        body.addView(caption("YOU · LIFETIME"), lp(dp(12)))
        pairRow(tile("TASKS DONE", "$tasks"), tile("TASKS / DAY", perDay))
        pairRow(tile("FOCUS TIME", focusHours), tile("LONGEST FOCUS", "${Game.best(act, "focus")} min"))
        pairRow(
            tile("BEST STREAK", "${Game.best(act, "streak")} days"),
            tile("QUESTS CLEARED", "${Game.total(act, "quests")}")
        )
        pairRow(
            tile("CUSTOM QUESTS", "${CustomQuests.all(act).size} made"),
            tile("CURRENT STREAK", "${Game.streak(act)} days")
        )
    }

    /** Today's mission: goal bar, streak and one line to get you moving. Counts only, no task names. */
    private fun missionCard(): LinearLayout {
        val s = Motivation.stats(act, prefs)
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground(act, Design.of(prefs))
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        card.addView(caption("TODAY'S MISSION"))
        card.addView(
            TextView(act).apply {
                text = if (s.goalMet) "GOAL HIT" else "${s.done} / ${s.goal} done"
                textSize = 22f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(Color.WHITE)
            },
            lp(dp(4))
        )
        card.addView(
            SegmentBar(act) { mint }.apply { frac = (s.done.toFloat() / s.goal.toFloat()).coerceAtMost(1f) },
            LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(8) }
        )
        card.addView(label(s.line, 11f, if (s.overdue > 0) danger else Color.WHITE), lp(dp(10)))
        card.addView(label("STREAK ${s.streak} DAYS", 9.5f, mint), lp(dp(4)))

        val goalRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        goalRow.addView(
            action("− GOAL", danger) {
                Motivation.setGoal(prefs, Motivation.goal(prefs) - 1)
                refresh()
            },
            LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) }
        )
        goalRow.addView(
            action("+ GOAL", mint) {
                Motivation.setGoal(prefs, Motivation.goal(prefs) + 1)
                refresh()
            },
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) }
        )
        card.addView(goalRow, lp(dp(10)))
        return card
    }

    // ---- quests ----

    private fun questsTab() {
        body.addView(missionCard(), lp(dp(4)))
        body.addView(caption("TODAY'S QUESTS"), lp(dp(14)))
        for (q in Game.quests(act)) {
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(cardBg, 12)
                setPadding(dp(10), dp(10), dp(10), dp(10))
            }
            row.addView(TextView(act).apply {
                text = if (q.done) "◉" else if (q.failed) "✕" else "○"
                textSize = 18f
                setTextColor(if (q.done) mint else if (q.failed) danger else muted)
                setPadding(0, 0, dp(10), 0)
            })
            val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            col.addView(label(q.title, 12.5f, if (q.done) muted else Color.WHITE))
            val bar = GameBar(act, if (q.failed) danger else mint, panelBg)
            bar.frac = if (q.done) 1f else q.progress.toFloat() / q.target.toFloat()
            col.addView(bar, LinearLayout.LayoutParams(-1, dp(4)).apply { topMargin = dp(6) })
            val prog = when {
                q.failed -> "too many unlocks"
                q.kind == 2 -> "${q.progress} unlocks so far"
                q.kind == 3 -> if (q.done) "planned" else "not yet"
                else -> "${minOf(q.progress, q.target)}/${q.target}"
            }
            col.addView(label(prog, 9.5f, muted), lp(dp(3)))
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(label("+30", 11f, gold))
            body.addView(row, lp(dp(6)))
        }
        body.addView(note("All three = +50 bonus. New quests at midnight."), lp(dp(8)))

        body.addView(caption("YOUR QUESTS"), lp(dp(14)))
        val mine = CustomQuests.all(act)
        if (mine.isEmpty()) body.addView(note("Nothing here yet. Make a quest for a habit or a goal."), lp(dp(4)))
        for (q in mine) body.addView(customRow(q), lp(dp(6)))
        body.addView(action("+ New quest", mint) { CustomQuests.editor(act, null) { refresh() } }, lp(dp(8)))
        body.addView(
            note("Tasks and focus minutes fill in on their own. Manual quests are a tap to check off. Each one pays +30."),
            lp(dp(6))
        )

        body.addView(action("Weekly review") { Game.showReview(act) }, lp(dp(14)))
        val fxOn = Game.fxOn(act)
        body.addView(action("Sound & haptics: " + if (fxOn) "ON" else "OFF", if (fxOn) mint else muted) {
            Game.setFx(act, !fxOn)
            refresh()
        }, lp(dp(6)))
        body.addView(note("Task = 10-25 xp · focus = 1 xp/min · xp is also spirit to spend in the Room."), lp(dp(10)))
    }

    // ---- boss ----

    private fun bossTab() {
        if (Game.bossActive(act)) {
            val hp = Game.bossHp(act)
            val max = Game.bossMax(act)
            val c = card()
            c.addView(GameIcon(act, Game.bossArt(act)), LinearLayout.LayoutParams(-1, dp(120)))
            c.addView(TextView(act).apply {
                text = Game.bossTitle(act)
                textSize = 14f
                typeface = mono
                gravity = Gravity.CENTER
                maxLines = 2
                setTextColor(Color.WHITE)
            }, lp(dp(4)))
            val bar = GameBar(act, danger, panelBg)
            bar.frac = hp.toFloat() / max.toFloat()
            c.addView(bar, LinearLayout.LayoutParams(-1, dp(10)).apply { topMargin = dp(10) })
            c.addView(TextView(act).apply {
                text = "HP $hp / $max"
                textSize = 10f
                typeface = mono
                gravity = Gravity.CENTER
                setTextColor(muted)
            }, lp(dp(4)))
            body.addView(c, lp(dp(4)))
            body.addView(note("Every focus minute you finish deals 1 damage, 15% chance of a crit (x2). Finishing the task itself defeats it instantly."), lp(dp(8)))
            body.addView(action("Start focus", mint) {
                onStartFocus?.invoke()
                hide()
            }, lp(dp(10)))
            body.addView(action("Abandon boss", danger) {
                Game.abandonBoss(act)
                refresh()
            }, lp(dp(6)))
        } else {
            body.addView(caption("PICK A BOSS"), lp(dp(4)))
            body.addView(note("Choose a task you keep avoiding. Focus sessions hit it; beating it pays a big bonus."), lp(dp(4)))
            val open = TaskStore.all().filter { !it.done }.sortedByDescending { it.priority }
            if (open.isEmpty()) {
                body.addView(note("No open tasks. Add one first."), lp(dp(14)))
            }
            for (t in open) {
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(cardBg, 12)
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    setOnClickListener {
                        Game.startBoss(act, t)
                        refresh()
                    }
                }
                row.addView(label(t.title, 12.5f).apply { maxLines = 2 }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(label("HP ${Game.bossHpFor(t)}", 10f, danger))
                body.addView(row, lp(dp(6)))
            }
        }
        body.addView(note("Bosses beaten: ${Game.bossWins(act)}"), lp(dp(12)))
    }

    // ---- room ----

    private fun roomTab() {
        val room = GameRoomView(act)
        val eq = mutableMapOf<String, String>()
        for (slot in Game.SLOTS) {
            Game.itemById(Game.equipped(act, slot))?.let { eq[slot] = it.id }
        }
        room.setState(eq, Game.ghostScale(act), mint, Game.stage(act))
        body.addView(room, LinearLayout.LayoutParams(-1, dp(230)).apply { topMargin = dp(4) })
        body.addView(
            note("Boo grows with focus time: ${Game.focusTotal(act)} min so far (Ghostling at 120, Spectre at 600, Phantom King at 1800)."),
            lp(dp(6))
        )

        val owned = Game.owned(act)
        val balance = Game.spirit(act)
        for (slot in Game.SLOTS) {
            body.addView(caption(Game.SLOT_NAMES[slot] ?: slot), lp(dp(12)))
            for (item in Game.SHOP.filter { it.slot == slot }) {
                val on = Game.equipped(act, slot) == item.id
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = rounded(cardBg, 12)
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                }
                row.addView(
                    GameIcon(act, item.id, false),
                    LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(10) }
                )
                row.addView(label(item.name, 12.5f), LinearLayout.LayoutParams(0, -2, 1f))
                val state: TextView = when {
                    on -> label("ON", 11f, mint).apply {
                        setOnClickListener { Game.unequip(act, slot); refresh() }
                    }
                    owned.contains(item.id) -> label("USE", 11f, Color.WHITE).apply {
                        setOnClickListener { Game.equip(act, item); refresh() }
                    }
                    else -> label("✦ ${item.cost}", 11f, if (balance >= item.cost) gold else muted).apply {
                        setOnClickListener {
                            if (Game.buy(act, item)) refresh()
                            else Toast.makeText(act, "Need ${item.cost - balance} more spirit", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                state.setPadding(dp(12), dp(6), dp(4), dp(6))
                row.addView(state)
                body.addView(row, lp(dp(5)))
            }
        }
    }

    // ---- stats ----

    private fun tile(title: String, value: String): LinearLayout {
        val c = card()
        c.addView(caption(title))
        c.addView(label(value, 16f, mint), lp(dp(3)))
        return c
    }

    private fun statsTab() {
        val key = Game.dayKey()
        val hasAccess = ScreenTime.hasAccess(act)
        val focusToday = Game.stat(act, "f", key)
        val tasksToday = Game.stat(act, "t", key)
        val screenToday = if (hasAccess) Game.screenMs(act, 0) else 0L

        fun pair(a: LinearLayout, b: LinearLayout) {
            val r = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            r.addView(a, LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
            body.addView(r, lp(dp(6)))
        }
        pair(tile("FOCUS TODAY", "$focusToday min"), tile("TASKS TODAY", "$tasksToday"))
        pair(
            tile("UNLOCKS", "${Game.unlocksToday(act)}"),
            tile("SCREEN TIME", if (hasAccess) fmtMs(screenToday) else "no access")
        )

        if (hasAccess) {
            val top = ScreenTime.today(act).top.firstOrNull()
            if (top != null) {
                val pm = act.packageManager
                val name = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(top.first, 0)).toString()
                } catch (_: Exception) {
                    top.first
                }
                body.addView(note("Most tempting app today: $name (${fmtMs(top.second)})"), lp(dp(8)))
            }
        } else {
            body.addView(note("Grant Usage Access (tap the screen-time line on the dashboard) for screen stats."), lp(dp(8)))
        }

        val labels = (6 downTo 0).map { dayLabel(it) }
        val focus = (6 downTo 0).map { Game.stat(act, "f", keyAgo(it)).toFloat() }
        val tasks = (6 downTo 0).map { Game.stat(act, "t", keyAgo(it)).toFloat() }

        body.addView(caption("FOCUS MINUTES · 7 DAYS"), lp(dp(12)))
        body.addView(GameChart(act, focus, labels, mint), LinearLayout.LayoutParams(-1, dp(110)))
        body.addView(caption("TASKS DONE · 7 DAYS"), lp(dp(10)))
        body.addView(GameChart(act, tasks, labels, gold), LinearLayout.LayoutParams(-1, dp(110)))
        if (hasAccess) {
            val hours = (6 downTo 0).map { Game.screenMs(act, it) / 3_600_000f }
            body.addView(caption("SCREEN HOURS · 7 DAYS"), lp(dp(10)))
            body.addView(GameChart(act, hours, labels, danger), LinearLayout.LayoutParams(-1, dp(110)))
        }

        body.addView(caption("LAST 12 WEEKS"), lp(dp(12)))
        body.addView(GameHeat(act, heatLevels(), mint), lp(dp(4)))
        body.addView(note("Brighter = more tasks and focus that day."), lp(dp(4)))
        lifetimeSection()
    }

    private fun keyAgo(days: Int): String {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_MONTH, -days)
        return Game.dayKey(c.timeInMillis)
    }

    private fun dayLabel(daysAgo: Int): String {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_MONTH, -daysAgo)
        return SimpleDateFormat("EEE", Locale.getDefault()).format(c.time).take(2)
    }

    private fun fmtMs(ms: Long): String {
        val m = ms / 60000
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }

    private fun heatLevels(): IntArray {
        val out = IntArray(84) { -1 }
        val todayRow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1 // Sunday = 0
        val todayIdx = 11 * 7 + todayRow
        for (ago in 0 until 84) {
            val idx = todayIdx - ago
            if (idx < 0) break
            val k = keyAgo(ago)
            val score = Game.stat(act, "t", k) + Game.stat(act, "f", k) / 25
            out[idx] = when {
                score <= 0 -> 0
                score < 3 -> 1
                score < 5 -> 2
                score < 8 -> 3
                else -> 4
            }
        }
        return out
    }
}
