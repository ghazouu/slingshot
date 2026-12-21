package com.example.slingshot

import android.app.Activity
import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

private const val FEATURE_DIALOG_THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert

/** Typing "todo: buy milk" in the drawer search adds a task instead of launching an app. */
object QuickCapture {
    private val pattern = Regex("^(todo|task)\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)

    /** "todo: call mom tomorrow 5pm" -> saved as a task. Returns true if consumed. */
    fun tryCapture(input: String): Boolean {
        val m = pattern.find(input.trim()) ?: return false
        val text = m.groupValues[2].trim().replace("\n", " ")
        if (text.isEmpty()) return false
        TaskStore.add(TaskParser.parse(text))
        return true
    }
}

/** One nudge when charging reaches 80%, and one when discharging drops below 20%. */
object ChargeAlert {
    private const val HIGH_SENT = "charge_80_sent"
    private const val LOW_SENT = "charge_20_sent"

    fun check(prefs: SharedPreferences, frac: Float, charging: Boolean): String? {
        val pct = (frac * 100).toInt()
        val ed = prefs.edit()
        var dirty = false
        // Re-arm the alerts when the charging state changes.
        if (!charging && prefs.getBoolean(HIGH_SENT, false)) { ed.putBoolean(HIGH_SENT, false); dirty = true }
        if (charging && prefs.getBoolean(LOW_SENT, false)) { ed.putBoolean(LOW_SENT, false); dirty = true }

        var msg: String? = null
        if (charging && pct >= 80 && !prefs.getBoolean(HIGH_SENT, false)) {
            ed.putBoolean(HIGH_SENT, true); dirty = true
            msg = "charged to $pct%, unplug me?"
        } else if (!charging && pct < 20 && !prefs.getBoolean(LOW_SENT, false)) {
            ed.putBoolean(LOW_SENT, true); dirty = true
            msg = "down to $pct%, plug me in?"
        }
        if (dirty) ed.apply()
        return msg
    }
}

/** Friction for chosen apps: a 5-second pause and a count of today's opens. */
object MindfulDelay {
    private const val SET_KEY = "mindful_pkgs"

    fun isMindful(prefs: SharedPreferences, pkg: String): Boolean =
        prefs.getStringSet(SET_KEY, emptySet())?.contains(pkg) == true

    fun toggle(prefs: SharedPreferences, pkg: String) {
        val s = HashSet(prefs.getStringSet(SET_KEY, emptySet()) ?: emptySet())
        if (!s.add(pkg)) s.remove(pkg)
        prefs.edit().putStringSet(SET_KEY, s).apply()
    }

    private fun dayKey(pkg: String): String =
        "open_" + SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(Date()) + "_" + pkg

    fun opensToday(prefs: SharedPreferences, pkg: String): Int = prefs.getInt(dayKey(pkg), 0)

    fun show(act: Activity, prefs: SharedPreferences, label: String, pkg: String, onGo: () -> Unit) {
        val d = act.resources.displayMetrics.density
        val seen = opensToday(prefs, pkg)
        val msg = TextView(act).apply {
            text = "Do you really want to open $label?\n\nYou've opened it $seen " +
                (if (seen == 1) "time" else "times") + " today."
            textSize = 14f
            setTextColor(Color.WHITE)
            setPadding((22 * d).toInt(), (16 * d).toInt(), (22 * d).toInt(), 0)
        }
        val handler = Handler(Looper.getMainLooper())
        val dlg = AlertDialog.Builder(act, FEATURE_DIALOG_THEME)
            .setView(msg)
            .setPositiveButton("Open (5)") { _, _ ->
                prefs.edit().putInt(dayKey(pkg), seen + 1).apply()
                onGo()
            }
            .setNegativeButton("Not now", null)
            .create()
        dlg.setOnDismissListener { handler.removeCallbacksAndMessages(null) }
        dlg.show()

        val btn = dlg.getButton(AlertDialog.BUTTON_POSITIVE)
        btn.isEnabled = false
        var left = 5
        handler.postDelayed(object : Runnable {
            override fun run() {
                left--
                if (left > 0) {
                    btn.text = "Open ($left)"
                    handler.postDelayed(this, 1000)
                } else {
                    btn.text = "Open"
                    btn.isEnabled = true
                }
            }
        }, 1000)
    }
}

/** Today's foreground time from Usage Access. */
object ScreenTime {
    data class Summary(val totalMs: Long, val top: List<Pair<String, Long>>)

    @Suppress("DEPRECATION")
    fun hasAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun today(ctx: Context): Summary {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val stats = usm.queryAndAggregateUsageStats(start, System.currentTimeMillis())
        val list = stats
            .filter { it.key != ctx.packageName && it.value.totalTimeInForeground > 0 }
            .map { it.key to it.value.totalTimeInForeground }
            .sortedByDescending { it.second }
        return Summary(list.sumOf { it.second }, list.take(3))
    }
}
