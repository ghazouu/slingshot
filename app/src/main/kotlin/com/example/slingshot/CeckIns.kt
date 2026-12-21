package com.example.slingshot

import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import java.util.Calendar

/**
 * Scheduled check-ins: a notification every few hours (8:00 to 22:00) that says what's still open,
 * including habits (repeating tasks). Plus a quiet ongoing "Today" notification that stays current.
 */
object CheckIns {
    const val ACTION = "com.example.slingshot.CHECKIN"
    private const val CH_CHECKIN = "checkins"
    private const val CH_TODAY = "today"
    private const val NOTE_TODAY = 9100
    private const val NOTE_CHECKIN = 9101
    private const val REQ_ALARM = 9102
    private const val REQ_OPEN = 9103
    private const val KEY_ON = "checkin_on"
    private const val KEY_EVERY = "checkin_every_h"
    private var listening = false

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences("astral", Context.MODE_PRIVATE)

    fun isOn(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_ON, true)

    fun everyHours(ctx: Context): Int = prefs(ctx).getInt(KEY_EVERY, 3)

    /** Called once from the launcher on start. Sets up channels, the alarm and the Today notification. */
    fun install(ctx: Context) {
        ensureChannels(ctx)
        schedule(ctx)
        if (!listening) {
            listening = true
            TaskStore.addListener { refreshToday(ctx.applicationContext) }
        }
        refreshToday(ctx)
    }

    fun toggle(ctx: Context) {
        prefs(ctx).edit().putBoolean(KEY_ON, !isOn(ctx)).apply()
        schedule(ctx)
        refreshToday(ctx)
    }

    fun chooseEvery(act: Activity, onChanged: () -> Unit) {
        val options = intArrayOf(2, 3, 4)
        val labels = options.map { "Every $it hours" }.toTypedArray()
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Check-in frequency")
            .setItems(labels) { _, which ->
                prefs(act).edit().putInt(KEY_EVERY, options[which]).apply()
                schedule(act)
                onChanged()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (!isOn(ctx)) {
            am.cancel(alarmIntent(ctx))
            return
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextSlotMillis(ctx), alarmIntent(ctx))
    }

    /** Next check-in: the next multiple of the chosen hours between 8:00 and 22:00, else 8:00 tomorrow. */
    private fun nextSlotMillis(ctx: Context): Long {
        val step = everyHours(ctx).coerceIn(1, 12)
        val now = System.currentTimeMillis()
        for (h in 8..22 step step) {
            val t = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, h)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            if (t > now + 60_000L) return t
        }
        return Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun alarmIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, REQ_ALARM,
        Intent(ACTION).setPackage(ctx.packageName),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private data class Summary(val open: Int, val overdue: Int, val habits: Int, val done: Int, val streak: Int)

    private fun summary(ctx: Context): Summary {
        val all = TaskStore.all()
        val open = all.filter { !it.done }
        val overdue = open.count { t -> t.due?.let { Dates.dayDiff(it) < 0 } == true }
        val habits = open.count { t -> t.repeat != "none" && (t.due == null || Dates.dayDiff(t.due!!) <= 0) }
        val done = all.count { t -> t.done && t.doneAt?.let { Dates.dayDiff(it) == 0 } == true }
        return Summary(open.size, overdue, habits, done, Game.streak(ctx))
    }

    private fun line(s: Summary): String = listOfNotNull(
        "${s.open} open",
        if (s.overdue > 0) "${s.overdue} overdue" else null,
        if (s.habits > 0) "${s.habits} habit${if (s.habits == 1) "" else "s"} left" else null,
        if (s.streak > 0) "streak ${s.streak}" else null
    ).joinToString(" · ")

    /** The check-in itself: only sent when something is still open, so it isn't noise. */
    fun notifyCheckIn(ctx: Context) {
        val s = summary(ctx)
        if (s.open == 0) return
        val title = if (s.overdue > 0) "Overdue. Go check." else "Check-in"
        val n = builder(ctx, CH_CHECKIN)
            .setContentTitle(title)
            .setContentText(line(s))
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setAutoCancel(true)
            .setContentIntent(openIntent(ctx))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(NOTE_CHECKIN, n)
    }

    /** The quiet ongoing "Today" notification. Updated whenever tasks change. */
    fun refreshToday(ctx: Context) {
        val s = summary(ctx)
        val text = if (s.open == 0) "All clear · streak ${s.streak}" else line(s)
        val n = builder(ctx, CH_TODAY)
            .setContentTitle("Today")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setOngoing(true)
            .setContentIntent(openIntent(ctx))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(NOTE_TODAY, n)
    }

    private fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_CHECKIN, "Check-ins", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_TODAY, "Today", NotificationManager.IMPORTANCE_LOW))
    }

    private fun builder(ctx: Context, channel: String): Notification.Builder =
        if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, channel) else Notification.Builder(ctx)

    private fun openIntent(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, REQ_OPEN,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

/** Fires at each check-in slot, sends the notification and books the next one. Also runs after reboot. */
class CheckInReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            CheckIns.schedule(ctx)
            CheckIns.refreshToday(ctx)
            return
        }
        if (CheckIns.isOn(ctx)) CheckIns.notifyCheckIn(ctx)
        CheckIns.schedule(ctx)
    }
}
