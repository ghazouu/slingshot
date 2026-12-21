package com.example.slingshot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * Square checkbox in the style of the reference: a thin-bordered box, and when done a bright
 * filled box with a check. The border takes the priority colour, so high-priority tasks stand out.
 */
class TaskCheck(ctx: Context, private val borderColor: Int) : View(ctx) {

    var done: Boolean = false
        set(v) {
            field = v
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val box = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = d * 1.2f
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(205, 210, 216)
    }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = d * 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.rgb(11, 18, 24)
    }
    private val rect = RectF()
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val inset = d * 1f
        rect.set(inset, inset, width - inset, height - inset)
        val r = d * 3f
        if (done) {
            c.drawRoundRect(rect, r, r, fillPaint)
            // check mark
            path.reset()
            val w = width.toFloat()
            val h = height.toFloat()
            path.moveTo(w * 0.28f, h * 0.52f)
            path.lineTo(w * 0.44f, h * 0.68f)
            path.lineTo(w * 0.74f, h * 0.36f)
            c.drawPath(path, tick)
        } else {
            box.color = borderColor
            c.drawRoundRect(rect, r, r, box)
        }
    }
}