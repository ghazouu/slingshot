package com.example.slingshot

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

// ---------------------------------------------------------------
// Model
// ---------------------------------------------------------------

data class Subtask(var id: String, var title: String, var done: Boolean)

data class Task(
    var id: String,
    var title: String,
    var notes: String = "",
    var list: String = "Inbox",
    var priority: Int = 0,            // 0 none, 1 low, 2 medium, 3 high
    var due: Long? = null,            // local epoch ms; date-only tasks sit at midnight
    var hasTime: Boolean = false,
    var remindAt: Long? = null,
    var repeat: String = "none",      // none, daily, weekdays, weekly, monthly
    var done: Boolean = false,
    var doneAt: Long? = null,
    val created: Long = System.currentTimeMillis(),
    var subtasks: MutableList<Subtask> = mutableListOf()
)

object Dates {
    const val DAY = 86_400_000L

    fun dayStart(ms: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Whole calendar days from today: negative = past, 0 = today. */
    fun dayDiff(ms: Long): Int =
        Math.round((dayStart(ms) - dayStart(System.currentTimeMillis())) / DAY.toDouble()).toInt()
}

object TaskFormat {
    fun dueText(t: Task): String {
        val due = t.due ?: return ""
        val loc = Locale.getDefault()
        val day = when (Dates.dayDiff(due)) {
            0 -> "Today"
            1 -> "Tomorrow"
            -1 -> "Yesterday"
            in 2..6 -> SimpleDateFormat("EEE", loc).format(due)
            else -> SimpleDateFormat("d MMM", loc).format(due)
        }
        return if (t.hasTime) day + " " + SimpleDateFormat("HH:mm", loc).format(due) else day
    }
}

// ---------------------------------------------------------------
// Storage: one JSON file in app files dir, plus an in-memory cache
// ---------------------------------------------------------------

object TaskStore {
    private const val FILE = "tasks.json"
    private var app: Context? = null
    private var loaded = false
    private val tasks = mutableListOf<Task>()
    private val lists = mutableListOf("Inbox")
    private val listeners = mutableListOf<() -> Unit>()

    fun ensureLoaded(ctx: Context) {
        if (loaded) return
        loaded = true
        app = ctx.applicationContext
        val f = File(ctx.filesDir, FILE)
        if (f.exists()) {
            try {
                val o = JSONObject(f.readText())
                lists.clear()
                o.optJSONArray("lists")?.let { a -> for (i in 0 until a.length()) lists.add(a.getString(i)) }
                tasks.clear()
                o.optJSONArray("tasks")?.let { a ->
                    for (i in 0 until a.length()) tasks.add(a.getJSONObject(i).toTask())
                }
            } catch (_: Exception) {
                f.renameTo(File(ctx.filesDir, "tasks.bak.json"))
            }
        } else {
            migrateOldTodos(ctx)
        }
        if (!lists.contains("Inbox")) lists.add(0, "Inbox")
    }

    /** Imports the old "1:title" / "0:title" todo lines once. */
    private fun migrateOldTodos(ctx: Context) {
        val raw = ctx.getSharedPreferences("astral", Context.MODE_PRIVATE).getString("todos", "") ?: ""
        raw.split("\n").filter { it.length > 2 }.forEach { line ->
            val done = line[0] == '1'
            tasks.add(Task(
                id = UUID.randomUUID().toString(),
                title = line.substring(2),
                done = done,
                doneAt = if (done) System.currentTimeMillis() else null
            ))
        }
        save()
    }

    fun all(): List<Task> = tasks.toList()
    fun lists(): List<String> = lists.toList()
    fun get(id: String): Task? = tasks.firstOrNull { it.id == id }

    fun addListener(l: () -> Unit) { listeners.add(l) }

    fun add(t: Task) {
        if (t.list.isBlank()) t.list = "Inbox"
        if (!lists.contains(t.list)) lists.add(t.list)
        tasks.add(t)
        persist(t)
    }

    fun update(t: Task) {
        if (t.list.isBlank()) t.list = "Inbox"
        if (!lists.contains(t.list)) lists.add(t.list)
        val i = tasks.indexOfFirst { it.id == t.id }
        if (i >= 0) tasks[i] = t else tasks.add(t)
        persist(t)
    }

    fun delete(id: String) {
        val t = get(id) ?: return
        tasks.remove(t)
        app?.let { Reminders.cancel(it, id); Reminders.dismiss(it, id) }
        save()
    }

    /** Completes a task. Repeating tasks roll forward to their next occurrence instead. */
    fun toggle(id: String) {
        val t = get(id) ?: return
        var completed = false
        if (!t.done && t.repeat != "none") {
            advance(t)
            completed = true
        } else {
            t.done = !t.done
            t.doneAt = if (t.done) System.currentTimeMillis() else null
            completed = t.done
        }
        if (completed) app?.let { Game.onTaskDone(it, t) }
        persist(t)
    }

    fun addList(name: String) {
        if (name.isBlank() || lists.contains(name)) return
        lists.add(name)
        save()
    }

    fun renameList(old: String, new: String) {
        val i = lists.indexOf(old)
        if (old == "Inbox" || i < 0 || new.isBlank() || lists.contains(new)) return
        lists[i] = new
        tasks.filter { it.list == old }.forEach { it.list = new }
        save()
    }

    fun deleteList(name: String) {
        if (name == "Inbox") return
        lists.remove(name)
        tasks.filter { it.list == name }.forEach { it.list = "Inbox" }
        if (!lists.contains("Inbox")) lists.add(0, "Inbox")
        save()
    }

    private fun persist(t: Task) {
        app?.let {
            if (t.done) { Reminders.cancel(it, t.id); Reminders.dismiss(it, t.id) }
            else Reminders.schedule(it, t)
        }
        save()
    }

    private fun save() {
        val c = app ?: return
        val o = JSONObject()
        o.put("lists", JSONArray(lists))
        o.put("tasks", JSONArray().apply { tasks.forEach { put(it.toJson()) } })
        File(c.filesDir, FILE).writeText(o.toString())
        listeners.toList().forEach { it() }
    }

    /** Moves a repeating task to its next occurrence after now, keeping the reminder offset. */
    private fun advance(t: Task) {
        val now = System.currentTimeMillis()
        val base = t.due ?: now
        val c = Calendar.getInstance().apply { timeInMillis = base }
        var guard = 0
        do {
            step(c, t.repeat)
        } while (c.timeInMillis <= now && ++guard < 400)
        val delta = c.timeInMillis - base
        t.due = c.timeInMillis
        t.remindAt = t.remindAt?.let { it + delta }
        t.subtasks.forEach { it.done = false }
    }

    private fun step(c: Calendar, rule: String) {
        when (rule) {
            "daily" -> c.add(Calendar.DAY_OF_MONTH, 1)
            "weekdays" -> {
                c.add(Calendar.DAY_OF_MONTH, 1)
                while (c.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                    c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
                    c.add(Calendar.DAY_OF_MONTH, 1)
                }
            }
            "weekly" -> c.add(Calendar.WEEK_OF_YEAR, 1)
            "monthly" -> c.add(Calendar.MONTH, 1)
        }
    }

    private fun Task.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("notes", notes)
        put("list", list)
        put("priority", priority)
        put("due", due ?: JSONObject.NULL)
        put("hasTime", hasTime)
        put("remindAt", remindAt ?: JSONObject.NULL)
        put("repeat", repeat)
        put("done", done)
        put("doneAt", doneAt ?: JSONObject.NULL)
        put("created", created)
        put("subtasks", JSONArray().apply {
            subtasks.forEach { s ->
                put(JSONObject().put("id", s.id).put("title", s.title).put("done", s.done))
            }
        })
    }

    private fun JSONObject.toTask(): Task {
        val subs = mutableListOf<Subtask>()
        optJSONArray("subtasks")?.let { a ->
            for (i in 0 until a.length()) {
                val s = a.getJSONObject(i)
                subs.add(Subtask(s.getString("id"), s.getString("title"), s.getBoolean("done")))
            }
        }
        return Task(
            id = getString("id"),
            title = getString("title"),
            notes = optString("notes", ""),
            list = optString("list", "Inbox"),
            priority = optInt("priority", 0),
            due = if (isNull("due")) null else getLong("due"),
            hasTime = optBoolean("hasTime", false),
            remindAt = if (isNull("remindAt")) null else getLong("remindAt"),
            repeat = optString("repeat", "none"),
            done = optBoolean("done", false),
            doneAt = if (isNull("doneAt")) null else getLong("doneAt"),
            created = optLong("created", 0L),
            subtasks = subs
        )
    }
}

// ---------------------------------------------------------------
// Natural-language entry: "call mom tomorrow 5pm !! #Work"
// ---------------------------------------------------------------

object TaskParser {
    private val prioRx = Regex("(?:^|\\s)(!{1,3})(?=\\s|$)")
    private val listRx = Regex("(?:^|\\s)#([\\p{L}\\d_-]+)")
    private val dayRx = Regex(
        "\\b(today|tomorrow|in\\s+(\\d+)\\s+days?|sunday|monday|tuesday|wednesday|thursday|friday|saturday)\\b",
        RegexOption.IGNORE_CASE
    )
    private val timeRx = Regex("(?:\\bat\\s+)?\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\b", RegexOption.IGNORE_CASE)
    private val weekdays = listOf("sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday")

    private fun cut(s: String, r: IntRange): String = s.replaceRange(r, " ").toString()

    /** A bare number is only a time when it has "at", a colon, or am/pm. */
    private fun isTime(m: MatchResult): Boolean =
        m.value.lowercase(Locale.getDefault()).startsWith("at") ||
            m.groupValues[2].isNotEmpty() || m.groupValues[3].isNotEmpty()

    fun parse(raw: String, now: Long = System.currentTimeMillis()): Task {
        var text = raw.trim()

        var priority = 0
        prioRx.find(text)?.let { m ->
            priority = m.groupValues[1].length
            text = cut(text, m.range)
        }

        var list = ""
        listRx.find(text)?.let { m ->
            val name = m.groupValues[1]
            list = TaskStore.lists().firstOrNull { it.equals(name, true) }
                ?: name.replaceFirstChar { c -> c.uppercase() }
            text = cut(text, m.range)
        }

        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        var hasDate = false
        dayRx.find(text)?.let { m ->
            val w = m.groupValues[1].lowercase(Locale.getDefault())
            when {
                w == "today" -> hasDate = true
                w == "tomorrow" -> {
                    cal.add(Calendar.DAY_OF_MONTH, 1)
                    hasDate = true
                }
                w.startsWith("in") -> {
                    cal.add(Calendar.DAY_OF_MONTH, m.groupValues[2].toInt())
                    hasDate = true
                }
                else -> {
                    val target = weekdays.indexOf(w) + 1
                    cal.add(Calendar.DAY_OF_MONTH, (target - cal.get(Calendar.DAY_OF_WEEK) + 7) % 7)
                    hasDate = true
                }
            }
            text = cut(text, m.range)
        }

        var hasTime = false
        timeRx.findAll(text).firstOrNull { isTime(it) }?.let { m ->
            var h = m.groupValues[1].toInt()
            val min = if (m.groupValues[2].isNotEmpty()) m.groupValues[2].toInt() else 0
            val ampm = m.groupValues[3].lowercase(Locale.getDefault())
            if (ampm == "pm" && h < 12) h += 12
            if (ampm == "am" && h == 12) h = 0
            if (h in 0..23 && min in 0..59) {
                cal.set(Calendar.HOUR_OF_DAY, h)
                cal.set(Calendar.MINUTE, min)
                hasTime = true
                text = cut(text, m.range)
            }
        }
        if (hasTime && !hasDate && cal.timeInMillis < now) cal.add(Calendar.DAY_OF_MONTH, 1)

        val title = text.replace(Regex("\\s+"), " ").trim().ifEmpty { raw.trim() }
        val due = if (hasDate || hasTime) cal.timeInMillis else null
        return Task(
            id = UUID.randomUUID().toString(),
            title = title,
            list = list,
            priority = priority,
            due = due,
            hasTime = hasTime,
            remindAt = if (hasTime) due else null
        )
    }
}

// ---------------------------------------------------------------
// Reminders: AlarmManager -> broadcast -> notification with Done / Snooze
// ---------------------------------------------------------------

object Reminders {
    const val CHANNEL = "tasks"
    const val ACTION_FIRE = "com.example.slingshot.TASK_FIRE"
    const val ACTION_DONE = "com.example.slingshot.TASK_DONE"
    const val ACTION_SNOOZE = "com.example.slingshot.TASK_SNOOZE"
    const val EXTRA_ID = "task_id"
    const val SNOOZE_MIN = 10

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val ch = NotificationChannel(CHANNEL, "Task reminders", NotificationManager.IMPORTANCE_HIGH)
        ch.description = "Reminders for tasks and todos"
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun pi(ctx: Context, action: String, id: String, create: Boolean): PendingIntent? {
        val i = Intent(ctx, ReminderReceiver::class.java).setAction(action).putExtra(EXTRA_ID, id)
        val flags = PendingIntent.FLAG_IMMUTABLE or
            (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE)
        return PendingIntent.getBroadcast(ctx, (action + id).hashCode(), i, flags)
    }

    fun schedule(ctx: Context, t: Task) {
        cancel(ctx, t.id)
        val at = t.remindAt ?: return
        if (t.done) return
        ctx.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx, ACTION_FIRE, t.id, true)!!)
    }

    fun cancel(ctx: Context, id: String) {
        pi(ctx, ACTION_FIRE, id, false)?.let {
            ctx.getSystemService(AlarmManager::class.java).cancel(it)
            it.cancel()
        }
    }

    fun dismiss(ctx: Context, id: String) {
        ctx.getSystemService(NotificationManager::class.java).cancel(id.hashCode())
    }

    fun rescheduleAll(ctx: Context) {
        val now = System.currentTimeMillis()
        TaskStore.all().filter { !it.done && (it.remindAt ?: 0L) > now }.forEach { schedule(ctx, it) }
    }

    fun notifyDue(ctx: Context, t: Task) {
        val open = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("open_tasks", true)
        val tap = PendingIntent.getActivity(
            ctx, t.id.hashCode(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(t.title)
            .setContentText(TaskFormat.dueText(t).ifEmpty { "Reminder" })
            .setContentIntent(tap)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(ctx, android.R.drawable.checkbox_on_background),
                "Done", pi(ctx, ACTION_DONE, t.id, true)
            ).build())
            .addAction(Notification.Action.Builder(
                Icon.createWithResource(ctx, android.R.drawable.ic_lock_idle_alarm),
                "Snooze ${SNOOZE_MIN}m", pi(ctx, ACTION_SNOOZE, t.id, true)
            ).build())
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(t.id.hashCode(), n)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context?, intent: Intent?) {
        val c = ctx ?: return
        val i = intent ?: return
        val id = i.getStringExtra(Reminders.EXTRA_ID) ?: return
        TaskStore.ensureLoaded(c)
        val t = TaskStore.get(id) ?: return
        when (i.action) {
            Reminders.ACTION_FIRE -> if (!t.done) Reminders.notifyDue(c, t)
            Reminders.ACTION_DONE -> {
                TaskStore.toggle(id)
                Reminders.dismiss(c, id)
            }
            Reminders.ACTION_SNOOZE -> {
                t.remindAt = System.currentTimeMillis() + Reminders.SNOOZE_MIN * 60_000L
                TaskStore.update(t)
                Reminders.dismiss(c, id)
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context?, intent: Intent?) {
        val c = ctx ?: return
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        TaskStore.ensureLoaded(c)
        Reminders.rescheduleAll(c)
    }
}
