package com.example.slingshot

import android.app.Activity
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Persona-style month calendar opened from the sidebar.
 * Markers: white = open tasks, red = overdue, grey = done, gold = countdown event.
 * Tap a day to see counts and event names. Task titles are never shown.
 */
class CalendarPanel(
    private val act: Activity,
    private val prefs: SharedPreferences,
    private val root: FrameLayout
) {
    private val d = act.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()
    private val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val accent: Int get() = Design.of(prefs).accent ?: Color.RED
    private val muted = Color.rgb(170, 170, 170)

    private val shown: Calendar = Calendar.getInstance()
    private var selected = 0
    private var overlay: FrameLayout? = null
    private lateinit var title: TextView
    private lateinit var grid: LinearLayout
    private lateinit var summary: TextView

    private class Marks(
        val open: Map<Int, Int>,
        val overdue: Set<Int>,
        val done: Map<Int, Int>,
        val events: Map<Int, List<String>>
    )

    fun isShowing(): Boolean = overlay != null

    fun show() {
        if (overlay != null) return
        shown.timeInMillis = System.currentTimeMillis()
        shown.set(Calendar.DAY_OF_MONTH, 1)
        selected = todayKey()

        title = TextView(act).apply {
            textSize = 13f
            typeface = bold
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            letterSpacing = 0.12f
        }
        grid = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        summary = TextView(act).apply {
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
        }

        val layer = FrameLayout(act).apply {
            setBackgroundColor(Color.argb(170, 0, 0, 0))
            alpha = 0f
            elevation = dp(40).toFloat()
            setOnClickListener { close() }
        }
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground(act, Design.of(prefs))
            setPadding(dp(18), dp(14), dp(18), dp(16))
            isClickable = true
        }

        val head = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(navButton("<") { shift(-1) })
        head.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(navButton(">") { shift(1) })
        card.addView(head)

        val names = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU").forEach { n ->
            names.addView(
                TextView(act).apply {
                    text = n
                    textSize = 8f
                    typeface = bold
                    setTextColor(muted)
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }
        card.addView(names, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        card.addView(grid, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        card.addView(summary, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        layer.addView(
            card,
            FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply {
                leftMargin = dp(20)
                rightMargin = dp(20)
            }
        )
        root.addView(layer, FrameLayout.LayoutParams(-1, -1))
        overlay = layer
        render()
        layer.animate().alpha(1f).setDuration(180).start()
    }

    fun close() {
        val layer = overlay ?: return
        overlay = null
        layer.animate()
            .alpha(0f)
            .setDuration(160)
            .withEndAction { root.removeView(layer) }
            .start()
    }

    private fun shift(months: Int) {
        shown.add(Calendar.MONTH, months)
        selected = 0
        render()
    }

    private fun keyOf(ms: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)
    }

    private fun todayKey(): Int = keyOf(System.currentTimeMillis())

    private fun marks(): Marks {
        val all = TaskStore.all()
        val open = all.filter { !it.done && it.due != null }
        val overdue = open.filter { Dates.dayDiff(it.due!!) < 0 }.map { keyOf(it.due!!) }.toSet()
        val openCount = open.groupingBy { keyOf(it.due!!) }.eachCount()
        val doneCount = all.filter { it.done && it.doneAt != null }
            .groupingBy { keyOf(it.doneAt!!) }
            .eachCount()
        val events = EventStore.all(prefs).groupBy({ keyOf(it.time) }, { it.name })
        return Marks(openCount, overdue, doneCount, events)
    }

    private fun render() {
        val m = marks()
        title.text = SimpleDateFormat("MMMM yyyy", Locale.US).format(shown.time).uppercase(Locale.US)
        grid.removeAllViews()

        val first = shown.clone() as Calendar
        first.set(Calendar.DAY_OF_MONTH, 1)
        val offset = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday first
        val days = first.getActualMaximum(Calendar.DAY_OF_MONTH)
        val y = first.get(Calendar.YEAR)
        val mo = first.get(Calendar.MONTH) + 1

        var day = 1 - offset
        repeat(6) {
            val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            repeat(7) {
                val num: Int? = if (day in 1..days) day else null
                val key = if (num != null) y * 10000 + mo * 100 + num else 0
                row.addView(cell(key, num, m), LinearLayout.LayoutParams(0, dp(46), 1f))
                day++
            }
            grid.addView(row)
        }
        summary.text = describe(selected, m)
    }

    private fun cell(key: Int, num: Int?, m: Marks): View {
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        if (num == null) return box

        val isToday = key == todayKey()
        val isSelected = key == selected
        box.addView(
            TextView(act).apply {
                text = num.toString()
                textSize = 11f
                typeface = bold
                gravity = Gravity.CENTER
                setTextColor(if (isToday) Color.BLACK else Color.WHITE)
                background = when {
                    isToday -> SlantDrawable(accent, Color.BLACK, d)
                    isSelected -> SlantDrawable(Color.rgb(45, 45, 45), accent, d)
                    else -> null
                }
                setPadding(dp(4), dp(6), dp(4), dp(2))
                setOnClickListener {
                    selected = key
                    render()
                }
            },
            LinearLayout.LayoutParams(-1, -2)
        )

        val dots = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        if (m.overdue.contains(key)) dots.addView(dot(Design.of(prefs).danger))
        if ((m.open[key] ?: 0) > 0) dots.addView(dot(Color.WHITE))
        if ((m.done[key] ?: 0) > 0) dots.addView(dot(Color.rgb(90, 90, 90)))
        if (m.events[key] != null) dots.addView(dot(Design.of(prefs).gold))
        box.addView(dots, LinearLayout.LayoutParams(-1, dp(8)))
        return box
    }

    private fun dot(color: Int): View = View(act).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
        layoutParams = LinearLayout.LayoutParams(dp(4), dp(4)).apply {
            leftMargin = dp(1)
            rightMargin = dp(1)
        }
    }

    private fun describe(key: Int, m: Marks): String {
        if (key == 0) return "Tap a day"
        val day = key % 100
        val mo = (key / 100) % 100
        val open = m.open[key] ?: 0
        val done = m.done[key] ?: 0
        val lines = mutableListOf("$day/$mo")
        lines.add(if (open == 0 && done == 0) "nothing due" else "$open open · $done done")
        m.events[key].orEmpty().forEach { lines.add("EVENT  $it") }
        return lines.joinToString("\n")
    }

    private fun navButton(label: String, onTap: () -> Unit): TextView = TextView(act).apply {
        text = label
        textSize = 14f
        typeface = bold
        setTextColor(Color.BLACK)
        background = SlantDrawable(accent, Color.BLACK, d)
        setPadding(dp(14), dp(4), dp(14), dp(6))
        setOnClickListener { onTap() }
    }
}
