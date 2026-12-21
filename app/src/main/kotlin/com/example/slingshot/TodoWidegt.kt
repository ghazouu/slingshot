package com.example.slingshot

import android.animation.ObjectAnimator
import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.text.TextUtils
import android.widget.LinearLayout
import android.widget.TextView

/** One tile per task, no titles. Done = accent, open = card with edge, overdue = danger. */
class TaskTiles(
    ctx: Context,
    private val accent: Int,
    private val danger: Int,
    private val card: Int,
    private val edgeColor: Int,
    private val slant: Boolean
) : View(ctx) {

    companion object {
        const val DONE = 0
        const val OPEN = 1
        const val OVERDUE = 2
        const val PER_ROW = 8
        const val MAX = 24
    }

    var states: List<Int> = emptyList()
        set(v) {
            field = v.take(MAX)
            requestLayout()
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = d * 1.6f
    }
    private val path = Path()
    private val rowH = d * 16f
    private val gap = d * 5f

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = View.MeasureSpec.getSize(widthSpec)
        val rows = Math.max(1, (states.size + PER_ROW - 1) / PER_ROW)
        setMeasuredDimension(w, (rows * (rowH + gap)).toInt())
    }

    override fun onDraw(c: Canvas) {
        val cell = width / PER_ROW.toFloat()
        val skew = if (slant) d * 4f else 0f
        states.forEachIndexed { i, s ->
            val col = i % PER_ROW
            val row = i / PER_ROW
            val l = col * cell + d * 2f
            val t = row * (rowH + gap) + d * 1f
            val r = l + cell - d * 5f
            val b = t + rowH
            path.reset()
            path.moveTo(l + skew, t)
            path.lineTo(r, t)
            path.lineTo(r - skew, b)
            path.lineTo(l, b)
            path.close()
            when (s) {
                DONE -> {
                    fill.color = accent
                    c.drawPath(path, fill)
                }
                OVERDUE -> {
                    fill.color = danger
                    c.drawPath(path, fill)
                }
                else -> {
                    fill.color = card
                    c.drawPath(path, fill)
                    edge.color = edgeColor
                    c.drawPath(path, edge)
                }
            }
        }
    }
}

/**
 * Dashboard Todo card. Counts, a daily goal bar, a streak and one line of motivation.
 * Never shows task names. The tag pulses while there's work left. Tapping opens Tasks.
 */
class TodoWidget(
    private val act: Activity,
    private val prefs: SharedPreferences,
    private val onOpen: () -> Unit
) : LinearLayout(act) {

    private val d = act.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()
    private val design = Design.of(prefs)
    private val accent = design.accent ?: design.info
    private val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private var pulse: ObjectAnimator? = null

    private val tag = TextView(act).apply {
        text = "TODO"
        textSize = 10f
        letterSpacing = 0.2f
        typeface = bold
        setTextColor(design.card)
        background = if (design.slant) SlantDrawable(accent, design.card, d)
        else GradientDrawable().apply {
            setColor(accent)
            cornerRadius = d * design.radius
        }
        setPadding(dp(16), dp(4), dp(16), dp(6))
    }
    private val countText = TextView(act).apply {
        textSize = 24f
        typeface = bold
        setTextColor(design.info)
    }
    private val caption = TextView(act).apply {
        textSize = 9f
        letterSpacing = 0.16f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        typeface = bold
        setTextColor(design.muted)
    }
    private val goalBar = SegmentBar(act) { accent }
    private val tiles = TaskTiles(act, accent, design.danger, design.card, design.muted, design.slant)
    private val lineText = TextView(act).apply {
        textSize = 9.5f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        typeface = bold
        setTextColor(design.info)
    }
    private val footer = TextView(act).apply {
        textSize = 9f
        letterSpacing = 0.08f
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        typeface = bold
        setTextColor(design.muted)
    }

    init {
        orientation = VERTICAL
        background = cardBackground(act, design)
        val side = if (design.slant) dp(20) else dp(12)
        setPadding(side, dp(10), side, dp(12))
        setOnClickListener { onOpen() }

        addView(tag, LayoutParams(-2, -2))

        addView(countText, LayoutParams(-1, -2).apply { topMargin = dp(6) })
        addView(caption, LayoutParams(-1, -2).apply { topMargin = dp(2) })

        addView(goalBar, LayoutParams(-1, dp(6)).apply { topMargin = dp(8) })
        addView(tiles, LayoutParams(-1, -2).apply { topMargin = dp(10) })
        addView(lineText, LayoutParams(-1, -2).apply { topMargin = dp(10) })
        addView(footer, LayoutParams(-1, -2).apply { topMargin = dp(4) })

        refresh()
    }

    fun refresh() {
        val s = Motivation.stats(act, prefs)

        countText.text = if (s.total > 0) "${s.done}/${s.total}" else "–"
        caption.text = when {
            s.goalMet -> "GOAL HIT"
            s.total > 0 -> "DONE TODAY · GOAL ${s.goal}"
            s.open > 0 -> "${s.open} OPEN"
            else -> "ALL CLEAR"
        }
        goalBar.frac = (s.done.toFloat() / s.goal.toFloat()).coerceAtMost(1f)
        tiles.states = s.tiles
        lineText.text = s.line
        lineText.setTextColor(if (s.overdue > 0) design.danger else design.info)

        val parts = mutableListOf<String>()
        if (s.streak > 0) parts.add("STREAK ${s.streak}")
        if (s.overdue > 0) parts.add("${s.overdue} OVERDUE")
        footer.text = if (parts.isEmpty()) "TAP TO OPEN" else parts.joinToString("  ·  ")
        footer.setTextColor(if (s.overdue > 0) design.danger else design.muted)

        // pulse the tag while there's work left, so it catches your eye
        if (s.open > 0 && !s.goalMet) {
            if (pulse == null) {
                pulse = ObjectAnimator.ofFloat(tag, "alpha", 1f, 0.45f).apply {
                    duration = 800
                    repeatCount = ObjectAnimator.INFINITE
                    repeatMode = ObjectAnimator.REVERSE
                    start()
                }
            }
        } else {
            pulse?.cancel()
            pulse = null
            tag.alpha = 1f
        }
    }
}
