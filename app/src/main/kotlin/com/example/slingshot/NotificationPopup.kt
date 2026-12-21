package com.example.slingshot

import android.app.Activity
import android.app.Notification
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Noctalia-style popups for incoming notifications. Each one slides in from the top-right,
 * stacks under the others (newest on top, at most three), and fades out on its own.
 * Tap = open the notification. Swipe right = dismiss the popup (the notification stays in the shade).
 */
class NotificationPopups(
    private val act: Activity,
    private val root: FrameLayout,
    topInset: Int,
    private val accent: () -> Int,
    private val iconFor: (String) -> Drawable?,
    private val labelFor: (String) -> String,
    private val onOpen: (StatusBarNotification) -> Unit
) {
    private companion object {
        const val VISIBLE_MS = 6_000L
        const val MAX_CARDS = 3
        const val SLIDE_DP = 320
    }

    private val d = act.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()
    private val mono = Typeface.MONOSPACE
    private val muted = Color.rgb(140, 153, 170)
    private val handler = Handler(Looper.getMainLooper())

    private val stack = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

    private class Card(val view: View, val sbn: StatusBarNotification, val expire: Runnable)

    /** Newest first. */
    private val cards = ArrayList<Card>()

    init {
        root.addView(
            stack,
            FrameLayout.LayoutParams(dp(300), -2, Gravity.TOP or Gravity.END).apply {
                topMargin = topInset + dp(8)
                rightMargin = dp(10)
            }
        )
    }

    fun isShowing(): Boolean = cards.isNotEmpty()

    fun push(sbn: StatusBarNotification) {
        if (cards.size >= MAX_CARDS) removeCard(cards.last())

        val holder = arrayOfNulls<Card>(1)
        val view = buildCard(
            sbn,
            onTap = {
                holder[0]?.let {
                    onOpen(sbn)
                    removeCard(it)
                }
            },
            onSwipe = { holder[0]?.let { removeCard(it) } }
        )
        val card = Card(view, sbn, Runnable { holder[0]?.let { removeCard(it) } })
        holder[0] = card

        cards.add(0, card)
        stack.addView(view, 0, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        view.translationX = dp(SLIDE_DP).toFloat()
        view.alpha = 0f
        view.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(440)
            .setInterpolator(OvershootInterpolator(1.1f))
            .start()
        view.findViewWithTag<View>("timer")?.let {
            it.animate().scaleX(0f).setDuration(VISIBLE_MS).start()
        }
        handler.postDelayed(card.expire, VISIBLE_MS)
    }

    /** Removes everything at once, e.g. when the launcher leaves the foreground. */
    fun clear() {
        cards.forEach { handler.removeCallbacks(it.expire) }
        cards.clear()
        stack.removeAllViews()
    }

    private fun removeCard(card: Card) {
        if (!cards.remove(card)) return
        handler.removeCallbacks(card.expire)
        card.view.animate().cancel()
        card.view.animate()
            .translationX(dp(SLIDE_DP).toFloat())
            .alpha(0f)
            .setDuration(230)
            .withEndAction { stack.removeView(card.view) }
            .start()
    }

    private fun buildCard(
        sbn: StatusBarNotification,
        onTap: () -> Unit,
        onSwipe: () -> Unit
    ): LinearLayout {
        val accentColor = accent()
        val ex = sbn.notification.extras
        val title: String = ex?.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text: String = ex?.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val app = labelFor(sbn.packageName)

        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xF2101920.toInt())
                cornerRadius = dp(16).toFloat()
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            elevation = dp(14).toFloat()
        }

        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            ImageView(act).apply {
                setImageDrawable(iconFor(sbn.packageName))
                scaleType = ImageView.ScaleType.FIT_CENTER
            },
            LinearLayout.LayoutParams(dp(30), dp(30))
        )

        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(4), 0)
        }
        col.addView(TextView(act).apply {
            this.text = app.uppercase()
            textSize = 8.5f
            letterSpacing = 0.14f
            typeface = mono
            setTextColor(accentColor)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        col.addView(
            TextView(act).apply {
                this.text = title.ifBlank { app }
                textSize = 12.5f
                typeface = Typeface.create(mono, Typeface.BOLD)
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) }
        )
        if (text.isNotBlank()) {
            col.addView(
                TextView(act).apply {
                    this.text = text
                    textSize = 10.5f
                    typeface = mono
                    setTextColor(muted)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) }
            )
        }
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(row)

        // thin timer line that empties while the popup is up
        card.addView(
            View(act).apply {
                tag = "timer"
                setBackgroundColor(accentColor)
                pivotX = 0f
            },
            LinearLayout.LayoutParams(-1, dp(2)).apply { topMargin = dp(8) }
        )

        var downX = 0f
        var dragging = false
        card.setOnClickListener { onTap() }
        card.setOnTouchListener { v, e ->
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
                        v.alpha = (1f - v.translationX / dp(SLIDE_DP)).coerceIn(0.2f, 1f)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    when {
                        !dragging -> v.performClick()
                        e.rawX - downX > dp(90) -> onSwipe()
                        else -> v.animate().translationX(0f).alpha(1f).setDuration(180).start()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.animate().translationX(0f).alpha(1f).setDuration(180).start()
                }
            }
            true
        }
        return card
    }
}
