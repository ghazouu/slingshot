package com.example.slingshot

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * A Noctalia-style card that slides in from the top-right while you're on the home screen.
 * It shows what's due, auto-hides after a few seconds, and can be dismissed with ✕ or a swipe right.
 * Tapping the card opens Tasks. Dismissing it keeps it quiet for a while.
 */
class TodoNudge(
    private val act: Activity,
    private val root: FrameLayout,
    topInset: Int,
    private val onOpen: () -> Unit,
    private val canShow: () -> Boolean
) {
    private companion object {
        const val SHOW_MS = 9_000L          // how long it stays before sliding away
        const val AGAIN_MS = 20 * 60_000L   // wait after it auto-hides
        const val SNOOZE_MS = 45 * 60_000L  // wait after you dismiss it
        const val PANEL_WAIT_MS = 2 * 60_000L
        const val RECHECK_MS = 15_000L      // how often to look at the task list
    }

    private val d = act.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()
    private val mono = Typeface.MONOSPACE
    private val muted = Color.rgb(140, 153, 170)
    private val mint = Theme.accent(act.getSharedPreferences("astral", Context.MODE_PRIVATE))
    private val handler = Handler(Looper.getMainLooper())
    private val slide = dp(320).toFloat()

    private var showing = false
    private var nextAt = System.currentTimeMillis() + 8_000L // first nudge a few seconds after launch
    private var downX = 0f
    private var dragging = false

    private val headline = TextView(act).apply {
        textSize = 13f
        typeface = Typeface.create(mono, Typeface.BOLD)
        setTextColor(Color.WHITE)
    }
    private val detail = TextView(act).apply {
        textSize = 10.5f
        typeface = mono
        setTextColor(muted)
        maxLines = 2
    }
    private val timerBar = View(act).apply {
        setBackgroundColor(mint)
        pivotX = 0f
    }
    private val card = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(0xF2101920.toInt())
            cornerRadius = dp(16).toFloat()
        }
        setPadding(dp(14), dp(12), dp(12), dp(12))
        elevation = dp(16).toFloat()
        visibility = View.GONE
    }

    private val autoHide = Runnable { leave(AGAIN_MS) }

    init {
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(act).apply {
            text = "TODO CHECK"
            textSize = 9f
            letterSpacing = 0.14f
            typeface = mono
            setTextColor(mint)
        })
        col.addView(headline, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        col.addView(detail, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(act).apply {
            text = "✕"
            textSize = 14f
            setTextColor(muted)
            setPadding(dp(10), dp(2), dp(2), dp(2))
            setOnClickListener { dismiss() }
        })
        card.addView(row)
        card.addView(timerBar, LinearLayout.LayoutParams(-1, dp(2)).apply { topMargin = dp(10) })
        card.setOnClickListener {
            hideNow()
            onOpen()
        }
        card.setOnTouchListener { v, e -> onSwipe(v, e) }

        root.addView(
            card,
            FrameLayout.LayoutParams(dp(280), -2, Gravity.TOP or Gravity.END).apply {
                topMargin = topInset + dp(8)
                rightMargin = dp(10)
            }
        )
    }

    /** Called about once a second from MainActivity's update loop. Cheap until the recheck time. */
    fun tick() {
        if (!canShow()) {
            if (showing) leave(PANEL_WAIT_MS)
            return
        }
        val now = System.currentTimeMillis()
        if (showing || now < nextAt) return
        nextAt = now + RECHECK_MS

        val open = TaskStore.all().filter { !it.done }
        if (open.isEmpty()) return

        val overdue = open.count { t -> t.due?.let { Dates.dayDiff(it) < 0 } == true }
        val today = open.count { t -> t.due?.let { Dates.dayDiff(it) == 0 } == true }
        headline.text = when {
            overdue > 0 -> "$overdue overdue" + if (today > 0) " · $today today" else ""
            today > 0 -> "$today due today"
            else -> "${open.size} open"
        }
        val next = open
            .sortedWith(compareBy<Task>({ it.due ?: Long.MAX_VALUE }, { -it.priority }))
            .first()
        val due = TaskFormat.dueText(next)
        detail.text = "Next: " + next.title + if (due.isEmpty()) "" else "  ·  $due"
        show()
    }

    private fun show() {
        showing = true
        card.animate().cancel()
        timerBar.animate().cancel()
        card.visibility = View.VISIBLE
        card.translationX = slide
        card.alpha = 0f
        card.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(460)
            .setInterpolator(OvershootInterpolator(1.1f))
            .start()
        timerBar.scaleX = 1f
        timerBar.animate().scaleX(0f).setDuration(SHOW_MS).start()
        handler.removeCallbacks(autoHide)
        handler.postDelayed(autoHide, SHOW_MS)
    }

    private fun dismiss() = leave(SNOOZE_MS)

    /** Used when the card is tapped open. */
    private fun hideNow() = leave(SNOOZE_MS)

    private fun leave(wait: Long) {
        if (!showing) return
        showing = false
        nextAt = System.currentTimeMillis() + wait
        handler.removeCallbacks(autoHide)
        timerBar.animate().cancel()
        card.animate()
            .translationX(slide)
            .alpha(0f)
            .setDuration(260)
            .withEndAction {
                card.visibility = View.GONE
                card.translationX = 0f
                card.alpha = 1f
            }
            .start()
    }

    /** Tap opens Tasks (handled by onClick); a rightward drag past 90dp dismisses; anything less springs back. */
    private fun onSwipe(v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downX
                if (dx > dp(8)) dragging = true
                if (dragging) {
                    v.translationX = dx.coerceAtLeast(0f)
                    v.alpha = (1f - v.translationX / slide).coerceIn(0.2f, 1f)
                }
            }
            MotionEvent.ACTION_UP -> {
                when {
                    !dragging -> v.performClick()
                    e.rawX - downX > dp(90) -> dismiss()
                    else -> v.animate().translationX(0f).alpha(1f).setDuration(180).start()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                v.animate().translationX(0f).alpha(1f).setDuration(180).start()
            }
        }
        return true
    }
}
