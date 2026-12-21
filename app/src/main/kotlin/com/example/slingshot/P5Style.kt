package com.example.slingshot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable

/**
 * Persona-style card: a slanted black panel with a white edge and a red band along the bottom.
 * Used by designs with slant = true.
 */
class SlantDrawable(
    private val fill: Int,
    private val slash: Int,
    density: Float
) : Drawable() {

    private val slantPx = 12f * density
    private val edgePx = 2f * density
    private val bandPx = 4f * density
    private val path = Path()
    private val band = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(c: Canvas) {
        val l = bounds.left + edgePx
        val t = bounds.top + edgePx
        val r = bounds.right - edgePx
        val b = bounds.bottom - edgePx
        val s = slantPx

        path.reset()
        path.moveTo(l + s, t)
        path.lineTo(r, t)
        path.lineTo(r - s, b)
        path.lineTo(l, b)
        path.close()

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = edgePx * 2
        paint.color = Color.WHITE
        c.drawPath(path, paint)

        paint.style = Paint.Style.FILL
        paint.color = fill
        c.drawPath(path, paint)

        c.save()
        c.clipPath(path)
        val bandTop = b - bandPx
        band.reset()
        band.moveTo(l - s, bandTop)
        band.lineTo(r, bandTop)
        band.lineTo(r - s, b)
        band.lineTo(l - s, b)
        band.close()
        paint.color = slash
        c.drawPath(band, paint)
        c.restore()
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Background for a dashboard card, chosen by the active design. */
fun cardBackground(ctx: Context, design: Design): Drawable {
    val density = ctx.resources.displayMetrics.density
    return if (design.slant) {
        SlantDrawable(design.card, design.accent ?: Color.RED, density)
    } else {
        GradientDrawable().apply {
            setColor(design.card)
            cornerRadius = density * design.radius
        }
    }
}
