package com.example.slingshot

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** A countdown event: a name and a local date (stored as local midnight in millis). */
data class CountEvent(val name: String, val time: Long)

/** Saves events in the launcher's preferences. */
object EventStore {
    private const val KEY = "count_events"
    private const val DAY_MS = 86_400_000.0

    fun all(p: SharedPreferences): MutableList<CountEvent> {
        val out = mutableListOf<CountEvent>()
        val raw = p.getString(KEY, null) ?: return out
        try {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(CountEvent(o.getString("name"), o.getLong("time")))
            }
        } catch (e: Exception) {
            // corrupt data: start empty rather than crash the launcher
        }
        return out.sortedBy { it.time }.toMutableList()
    }

    private fun save(p: SharedPreferences, list: List<CountEvent>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("name", it.name).put("time", it.time)) }
        p.edit().putString(KEY, a.toString()).apply()
    }

    fun add(p: SharedPreferences, e: CountEvent) = save(p, all(p) + e)

    fun remove(p: SharedPreferences, e: CountEvent) = save(p, all(p).filter { it != e })

    /** Local midnight today. */
    fun todayMidnight(): Long = midnight(Calendar.getInstance())

    /** Whole days from today: 0 = today, negative = already passed. */
    fun daysUntil(e: CountEvent): Int = Math.round((e.time - todayMidnight()) / DAY_MS).toInt()

    fun midnight(c: Calendar): Long = c.apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/**
 * Dashboard event card: counts down to the next upcoming event.
 * Tap it to add or delete events. Everything about this card lives in this file.
 */
class EventCounterWidget(
    private val act: Activity,
    private val prefs: SharedPreferences
) : LinearLayout(act) {

    private val d = act.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()
    private val design = Design.of(prefs)
    private val accent = Theme.accent(prefs)
    private val mono = Typeface.MONOSPACE

    private val bigText = TextView(act).apply {
        textSize = 18f
        typeface = Typeface.create(mono, Typeface.BOLD)
        setTextColor(accent)
    }
    private val unitText = TextView(act).apply {
        textSize = 9f
        typeface = mono
        setTextColor(design.muted)
    }
    private val nameText = TextView(act).apply {
        textSize = 10f
        typeface = mono
        setTextColor(Color.WHITE)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    private val footer = TextView(act).apply {
        textSize = 8.5f
        typeface = mono
        setTextColor(design.muted)
    }

    init {
        orientation = VERTICAL
        val side = if (design.slant) dp(18) else dp(12)
        setPadding(side, dp(10), side, dp(10))
        background = cardBackground(act, design)
        addView(TextView(act).apply {
            text = "EVENT"
            textSize = 9f
            letterSpacing = 0.14f
            typeface = mono
            setTextColor(design.muted)
        })

        val row = LinearLayout(act).apply {
            orientation = HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        row.addView(bigText)
        row.addView(unitText, LayoutParams(-2, -2).apply { leftMargin = dp(6); bottomMargin = dp(4) })
        addView(row, LayoutParams(-1, -2).apply { topMargin = dp(2) })
        addView(nameText, LayoutParams(-1, -2).apply { topMargin = dp(2) })
        addView(footer, LayoutParams(-1, -2).apply { topMargin = dp(4) })

        setOnClickListener { showEventEditor(act, prefs) { refresh() } }
        refresh()
    }

    fun refresh() {
        val upcoming = EventStore.all(prefs).filter { EventStore.daysUntil(it) >= 0 }
        val next = upcoming.firstOrNull()
        if (next == null) {
            bigText.text = "–"
            unitText.text = ""
            nameText.text = "No events"
            footer.text = "tap to add"
            return
        }
        val days = EventStore.daysUntil(next)
        bigText.text = if (days == 0) "today" else "$days"
        unitText.text = when (days) {
            0 -> ""
            1 -> "day"
            else -> "days"
        }
        nameText.text = next.name
        val more = upcoming.size - 1
        footer.text = if (more > 0) "+$more more · tap to edit" else "tap to edit"
    }
}

private fun parseEventDate(s: String): Long? = try {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
    val date = fmt.parse(s) ?: return null
    EventStore.midnight(Calendar.getInstance().apply { time = date })
} catch (e: Exception) {
    null
}

/** Lists events (tap one to delete it) and offers Add event. */
fun showEventEditor(act: Activity, prefs: SharedPreferences, onChanged: () -> Unit) {
    val events = EventStore.all(prefs)
    val labels = events.map { "✕  ${it.name}  ·  ${EventStore.daysUntil(it)} d" }.toMutableList()
    labels.add("+ Add event")
    AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle("Events")
        .setItems(labels.toTypedArray()) { _, which ->
            if (which < events.size) {
                val target = events[which]
                AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Delete \"${target.name}\"?")
                    .setPositiveButton("Delete") { _, _ ->
                        EventStore.remove(prefs, target)
                        onChanged()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            } else {
                showAddEvent(act, prefs, onChanged)
            }
        }
        .setNegativeButton("Close", null)
        .show()
}

private fun showAddEvent(act: Activity, prefs: SharedPreferences, onChanged: () -> Unit) {
    val d = act.resources.displayMetrics.density
    val box = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setPadding((18 * d).toInt(), (10 * d).toInt(), (18 * d).toInt(), 0)
    }
    val nameField = EditText(act).apply {
        hint = "Event name, e.g. Holiday"
        isSingleLine = true
    }
    val dateField = EditText(act).apply {
        hint = "Date yyyy-mm-dd, e.g. 2026-12-25"
        inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE
        isSingleLine = true
    }
    box.addView(nameField)
    box.addView(dateField, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * d).toInt() })

    val dlg = AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle("New event")
        .setView(box)
        .setPositiveButton("Save", null)
        .setNegativeButton("Cancel", null)
        .create()
    dlg.setOnShowListener {
        dlg.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val name = nameField.text.toString().trim()
            val time = parseEventDate(dateField.text.toString().trim())
            when {
                name.isEmpty() -> Toast.makeText(act, "Give it a name", Toast.LENGTH_SHORT).show()
                time == null -> Toast.makeText(act, "Date must look like 2026-12-25", Toast.LENGTH_SHORT).show()
                else -> {
                    EventStore.add(prefs, CountEvent(name, time))
                    onChanged()
                    dlg.dismiss()
                }
            }
        }
    }
    dlg.show()
}
