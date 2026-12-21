package com.example.slingshot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View

/** Five small bars under the sidebar clock. They bounce while music plays and sit flat when it stops. */
class WakeBars(ctx: Context, private var color: Int) : View(ctx) {

    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var playing = false
    private val phase = floatArrayOf(0f, 1.3f, 2.6f, 0.7f, 2.0f)

    fun setPlaying(on: Boolean) {
        if (playing == on) return
        playing = on
        invalidate()
    }

    fun setColor(c: Int) {
        color = c
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w == 0f || h == 0f) return
        val n = phase.size
        val gap = d * 2.5f
        val barW = (w - gap * (n - 1)) / n
        val t = SystemClock.uptimeMillis() / 1000f
        paint.color = color
        for (i in 0 until n) {
            val level = if (playing) {
                0.25f + 0.75f * ((Math.sin((t * 5f + phase[i]).toDouble()) + 1.0) / 2.0).toFloat()
            } else {
                0.12f
            }
            val bh = h * level
            val x = i * (barW + gap)
            c.drawRoundRect(x, h - bh, x + barW, h, barW / 2f, barW / 2f, paint)
        }
        if (playing) postInvalidateOnAnimation()
    }
}
