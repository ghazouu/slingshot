package com.example.slingshot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View

/** Small vector-style icons drawn on a 24x24 unit grid so we don't depend on font glyphs. */
class IconView(context: Context, kind: Int, color: Int) : View(context) {
    companion object {
        const val PREV = 0
        const val NEXT = 1
        const val PLAY = 2
        const val PAUSE = 3
        const val PLAY_RING = 4
        const val PAUSE_RING = 5
        const val BELL = 6
        const val LIST = 7
        const val GRID = 8
        const val LOGO = 9
        const val PLUS = 10
        const val BOLT = 11
        const val WIFI = 12
        const val BLUETOOTH = 13
        const val PLANE = 14
        const val PIN = 15
        const val SUN = 16
        const val SPEAKER = 17
        const val MOON = 18
        const val GEAR = 19
        const val SIGNAL = 20
        const val SLIDERS = 21
        const val WIDGETS = 22
        const val GRIP = 23
        const val FOCUS = 24
    }

    var kind: Int = kind
        set(v) { field = v; invalidate() }
    var tint: Int = color
        set(v) { field = v; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val cut = Path()
    private val rect = RectF()

    private fun fill() { p.style = Paint.Style.FILL }
    private fun stroke(w: Float = 1.8f) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = w
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
    }

    private fun tri(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
        path.reset()
        path.moveTo(x1, y1); path.lineTo(x2, y2); path.lineTo(x3, y3); path.close()
        c.drawPath(path, p)
    }

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height) / 24f
        c.save()
        c.translate((width - 24 * s) / 2f, (height - 24 * s) / 2f)
        c.scale(s, s)
        p.color = tint

        when (kind) {
            PREV -> {
                fill()
                c.drawRect(6f, 7f, 8f, 17f, p)
                tri(c, 18f, 7f, 18f, 17f, 9.5f, 12f)
            }
            NEXT -> {
                fill()
                c.drawRect(16f, 7f, 18f, 17f, p)
                tri(c, 6f, 7f, 6f, 17f, 14.5f, 12f)
            }
            PLAY -> {
                fill()
                tri(c, 8f, 6f, 8f, 18f, 18f, 12f)
            }
            PAUSE -> {
                fill()
                c.drawRect(8f, 7f, 10.5f, 17f, p)
                c.drawRect(13.5f, 7f, 16f, 17f, p)
            }
            PLAY_RING, PAUSE_RING -> {
                stroke(1.6f)
                c.drawCircle(12f, 12f, 9f, p)
                fill()
                if (kind == PLAY_RING) {
                    tri(c, 10f, 8.5f, 10f, 15.5f, 15.5f, 12f)
                } else {
                    c.drawRect(9.6f, 8.5f, 11.4f, 15.5f, p)
                    c.drawRect(12.6f, 8.5f, 14.4f, 15.5f, p)
                }
            }
            BELL -> {
                fill()
                path.reset()
                path.moveTo(6f, 17f)
                path.lineTo(7.5f, 15.5f)
                path.lineTo(7.5f, 10f)
                rect.set(7.5f, 4.5f, 16.5f, 15.5f)
                path.arcTo(rect, 180f, 180f)
                path.lineTo(16.5f, 15.5f)
                path.lineTo(18f, 17f)
                path.close()
                c.drawPath(path, p)
                c.drawCircle(12f, 19.5f, 1.8f, p)
            }
            LIST -> {
                stroke(1.8f)
                c.drawLine(5f, 7f, 19f, 7f, p)
                c.drawLine(8f, 12f, 19f, 12f, p)
                c.drawLine(5f, 17f, 19f, 17f, p)
            }
            GRID -> {
                fill()
                for (i in 0..2) for (j in 0..2) {
                    val l = 5.2f + i * 5.4f
                    val t = 5.2f + j * 5.4f
                    rect.set(l, t, l + 3.6f, t + 3.6f)
                    c.drawRoundRect(rect, 0.8f, 0.8f, p)
                }
            }
            LOGO -> {
                stroke(1.6f)
                rect.set(6f, 6f, 18f, 18f)
                c.drawRoundRect(rect, 2f, 2f, p)
                c.drawLine(6f, 10f, 18f, 10f, p)
                c.drawLine(12f, 10f, 12f, 18f, p)
            }
            PLUS -> {
                stroke(1.8f)
                c.drawLine(12f, 7f, 12f, 17f, p)
                c.drawLine(7f, 12f, 17f, 12f, p)
            }
            BOLT -> {
                fill()
                path.reset()
                path.moveTo(13.5f, 3f)
                path.lineTo(6f, 13f)
                path.lineTo(11f, 13f)
                path.lineTo(10f, 21f)
                path.lineTo(18f, 10f)
                path.lineTo(13f, 10f)
                path.close()
                c.drawPath(path, p)
            }
            WIFI -> {
                stroke(1.8f)
                for (r in floatArrayOf(4f, 8f, 12f)) {
                    rect.set(12f - r, 19f - r, 12f + r, 19f + r)
                    c.drawArc(rect, 225f, 90f, false, p)
                }
                fill()
                c.drawCircle(12f, 18.2f, 1.4f, p)
            }
            BLUETOOTH -> {
                stroke(1.6f)
                path.reset()
                path.moveTo(7f, 8f); path.lineTo(17f, 16f); path.lineTo(12f, 20f)
                path.lineTo(12f, 4f); path.lineTo(17f, 8f); path.lineTo(7f, 16f)
                c.drawPath(path, p)
            }
            PLANE -> {
                stroke(1.7f)
                c.drawLine(12f, 3f, 12f, 21f, p)
                path.reset()
                path.moveTo(4f, 13.5f); path.lineTo(12f, 9f); path.lineTo(20f, 13.5f)
                c.drawPath(path, p)
                path.reset()
                path.moveTo(8.5f, 20f); path.lineTo(12f, 18f); path.lineTo(15.5f, 20f)
                c.drawPath(path, p)
            }
            PIN -> {
                stroke(1.7f)
                c.drawCircle(12f, 10f, 4.5f, p)
                path.reset()
                path.moveTo(8.3f, 12.8f); path.lineTo(12f, 21f); path.lineTo(15.7f, 12.8f)
                c.drawPath(path, p)
            }
            SUN -> {
                fill()
                c.drawCircle(12f, 12f, 4f, p)
                stroke(1.6f)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    c.drawLine(
                        12f + (7.0 * Math.cos(a)).toFloat(), 12f + (7.0 * Math.sin(a)).toFloat(),
                        12f + (9.5 * Math.cos(a)).toFloat(), 12f + (9.5 * Math.sin(a)).toFloat(), p
                    )
                }
            }
            SPEAKER -> {
                fill()
                path.reset()
                path.moveTo(5f, 10f); path.lineTo(9f, 10f); path.lineTo(14f, 6f)
                path.lineTo(14f, 18f); path.lineTo(9f, 14f); path.lineTo(5f, 14f); path.close()
                c.drawPath(path, p)
                stroke(1.6f)
                rect.set(9f, 8f, 19f, 16f)
                c.drawArc(rect, -50f, 100f, false, p)
            }
            MOON -> {
                fill()
                path.reset()
                path.addCircle(12f, 12f, 8f, Path.Direction.CW)
                cut.reset()
                cut.addCircle(16f, 9f, 7f, Path.Direction.CW)
                path.op(cut, Path.Op.DIFFERENCE)
                c.drawPath(path, p)
            }
            GEAR -> {
                stroke(1.7f)
                c.drawCircle(12f, 12f, 4.5f, p)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    c.drawLine(
                        12f + (6.8 * Math.cos(a)).toFloat(), 12f + (6.8 * Math.sin(a)).toFloat(),
                        12f + (9.2 * Math.cos(a)).toFloat(), 12f + (9.2 * Math.sin(a)).toFloat(), p
                    )
                }
            }
            SIGNAL -> {
                fill()
                rect.set(5f, 15f, 8f, 19f); c.drawRoundRect(rect, 0.8f, 0.8f, p)
                rect.set(10.5f, 11f, 13.5f, 19f); c.drawRoundRect(rect, 0.8f, 0.8f, p)
                rect.set(16f, 6f, 19f, 19f); c.drawRoundRect(rect, 0.8f, 0.8f, p)
            }
            SLIDERS -> {
                stroke(1.6f)
                c.drawLine(5f, 8f, 19f, 8f, p)
                c.drawLine(5f, 16f, 19f, 16f, p)
                fill()
                c.drawCircle(9f, 8f, 2.4f, p)
                c.drawCircle(15f, 16f, 2.4f, p)
            }
            WIDGETS -> {
                fill()
                rect.set(5f, 5f, 11f, 11f); c.drawRoundRect(rect, 1.2f, 1.2f, p)
                rect.set(5f, 13f, 11f, 19f); c.drawRoundRect(rect, 1.2f, 1.2f, p)
                rect.set(13f, 13f, 19f, 19f); c.drawRoundRect(rect, 1.2f, 1.2f, p)
                stroke(1.8f)
                c.drawLine(16f, 5.5f, 16f, 10.5f, p)
                c.drawLine(13.5f, 8f, 18.5f, 8f, p)
            }
            FOCUS -> {
                stroke(1.7f)
                c.drawCircle(12f, 12f, 8.5f, p)
                c.drawCircle(12f, 12f, 4.5f, p)
                fill()
                c.drawCircle(12f, 12f, 1.5f, p)
            }
            GRIP -> {
                stroke(1.6f)
                c.drawLine(19f, 7f, 7f, 19f, p)
                c.drawLine(19f, 12f, 12f, 19f, p)
                c.drawLine(19f, 17f, 17f, 19f, p)
            }
        }
        c.restore()
    }
}

/** Progress ring with optional centre label ("3" + "/5"). */
class RingView(context: Context) : View(context) {
    private var fraction = 0f
    private var label = ""
    private var sub = ""
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(40, 54, 66)
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.rgb(105, 220, 195)
    }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(140, 153, 170)
        typeface = Typeface.MONOSPACE
    }
    private val oval = RectF()

    fun setAccent(color: Int) {
        arc.color = color
        invalidate()
    }

    fun update(fraction: Float, label: String = "", sub: String = "") {
        this.fraction = fraction
        this.label = label
        this.sub = sub
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        val sw = size * 0.12f
        val cx = width / 2f
        val cy = height / 2f
        val r = size / 2f - sw / 2f - 1f
        if (r <= 0f) return

        track.strokeWidth = sw
        arc.strokeWidth = sw
        canvas.drawCircle(cx, cy, r, track)

        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) {
            oval.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawArc(oval, -90f, 360f * f, false, arc)
        }

        if (label.isNotEmpty()) {
            big.textSize = r * 0.8f
            small.textSize = r * 0.4f
            val bw = big.measureText(label)
            val sw2 = small.measureText(sub)
            val x = cx - (bw + sw2) / 2f
            val y = cy + big.textSize * 0.35f
            canvas.drawText(label, x, y, big)
            if (sub.isNotEmpty()) canvas.drawText(sub, x + bw, y, small)
        }
    }
}

/** Vertical battery tile with a smiley that fills with charge level. */
class BatteryView(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private var fraction = 0f
    private var charging = false

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(11, 18, 24) }
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(110, 190, 205) }
    private val face = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bolt = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val bp = Path()
    private val rect = RectF()

    fun update(fraction: Float, charging: Boolean) {
        this.fraction = fraction
        this.charging = charging
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = 14f * d

        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, bg)

        val fillH = h * fraction.coerceIn(0f, 1f)
        canvas.save()
        clip.reset()
        clip.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.clipPath(clip)
        canvas.drawRect(0f, h - fillH, w, h, fillP)
        canvas.restore()

        // bolt
        bolt.color = if (charging) Color.rgb(105, 220, 195) else Color.rgb(90, 105, 120)
        val s = d * 0.7f
        canvas.save()
        canvas.translate(w / 2f - 12f * s, 6f * d)
        canvas.scale(s, s)
        bp.reset()
        bp.moveTo(13.5f, 3f); bp.lineTo(6f, 13f); bp.lineTo(11f, 13f)
        bp.lineTo(10f, 21f); bp.lineTo(18f, 10f); bp.lineTo(13f, 10f); bp.close()
        canvas.drawPath(bp, bolt)
        canvas.restore()

        // face
        val inFill = fillH >= 26f * d
        face.color = if (inFill) Color.rgb(15, 45, 55) else Color.rgb(140, 153, 170)
        val cy = h - maxOf(fillH, 26f * d) / 2f
        face.style = Paint.Style.FILL
        canvas.drawCircle(w * 0.36f, cy - 3f * d, 2f * d, face)
        canvas.drawCircle(w * 0.64f, cy - 3f * d, 2f * d, face)
        face.style = Paint.Style.STROKE
        face.strokeWidth = 1.6f * d
        face.strokeCap = Paint.Cap.ROUND
        rect.set(w * 0.4f, cy - 1f * d, w * 0.6f, cy + 5f * d)
        canvas.drawArc(rect, 20f, 140f, false, face)
        rect.set(0f, 0f, w, h)
    }
}

/** Boo: a pixel ghost whose mood follows battery / charging / time of day. Tap it! */
class GhostView(context: Context) : View(context) {
    companion object {
        const val CHILL = 0
        const val SLEEPY = 1
        const val SCARED = 2
        const val HAPPY = 3
    }

    var mood = CHILL
        set(v) { if (field != v) { field = v; invalidate() } }
    var glassesOn = true
        set(v) { field = v; invalidate() }

    private var partyUntil = 0L
    private val base = Color.rgb(120, 130, 145)
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = base }
    private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(5, 8, 10) }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(235, 240, 245) }
    private val sweat = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(90, 170, 240) }
    private val cheek = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(240, 110, 160) }
    private val zP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(200, 210, 220)
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }
    private val heartP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(240, 110, 160)
        textAlign = Paint.Align.CENTER
    }

    private val pattern = arrayOf(
        "....XXXX....",
        "..XXXXXXXX..",
        ".XXXXXXXXXX.",
        ".XXXXXXXXXX.",
        ".XXXXXXXXXX.",
        ".XXXXXXXXXX.",
        ".XXXXXXXXXX.",
        ".XXXXXXXXXX.",
        ".XXXXXXXXXX.",
        ".XXXXXXXXXX.",
        ".XX.XXXX.XX.",
        ".X...XX...X."
    )

    fun party() {
        partyUntil = SystemClock.uptimeMillis() + 2500L
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        if (now < partyUntil) {
            val hue = (now % 1250L) * 360f / 1250f
            body.color = Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.95f))
            postInvalidateOnAnimation()
        } else {
            body.color = base
        }

        val cell = minOf(width, height) * 0.8f / 12f
        val ox = (width - cell * 12) / 2f
        val oy = (height - cell * 12) / 2f

        fun r(x: Float, y: Float, w: Float, h: Float, p: Paint) =
            canvas.drawRect(ox + x * cell, oy + y * cell, ox + (x + w) * cell, oy + (y + h) * cell, p)

        for (y in pattern.indices) for (x in pattern[y].indices) {
            if (pattern[y][x] == 'X') r(x.toFloat(), y.toFloat(), 1f, 1f, body)
        }

        when (mood) {
            CHILL -> if (glassesOn) {
                r(1f, 3f, 10f, 1f, dark)
                r(1f, 4f, 4f, 1f, dark)
                r(7f, 4f, 4f, 1f, dark)
                r(2f, 5f, 2f, 1f, dark)
                r(8f, 5f, 2f, 1f, dark)
                r(2f, 4f, 1f, 1f, white)
                r(8f, 4f, 1f, 1f, white)
            } else {
                r(3f, 4f, 1f, 2f, dark)
                r(8f, 4f, 1f, 2f, dark)
            }
            SLEEPY -> {
                r(2.5f, 4.8f, 2f, 0.5f, dark)
                r(7.5f, 4.8f, 2f, 0.5f, dark)
                zP.textSize = cell * 2.2f
                canvas.drawText("zZ", ox + 10.5f * cell, oy + 1.6f * cell, zP)
            }
            SCARED -> {
                r(2f, 3f, 3f, 3f, white)
                r(7f, 3f, 3f, 3f, white)
                r(3f, 4f, 1f, 2f, dark)
                r(8f, 4f, 1f, 2f, dark)
                r(5f, 7f, 2f, 1.5f, dark)
                r(10.5f, 2f, 1f, 1.5f, sweat)
            }
            HAPPY -> {
                r(2.5f, 5f, 1f, 1f, dark); r(3.5f, 4f, 1f, 1f, dark); r(4.5f, 5f, 1f, 1f, dark)
                r(6.5f, 5f, 1f, 1f, dark); r(7.5f, 4f, 1f, 1f, dark); r(8.5f, 5f, 1f, 1f, dark)
                r(1.5f, 6f, 1.5f, 1f, cheek)
                r(9f, 6f, 1.5f, 1f, cheek)
                heartP.textSize = cell * 2.2f
                canvas.drawText("♥", ox + 10.5f * cell, oy + 1.6f * cell, heartP)
            }
        }
    }
}

class AnalogClockView(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(11, 18, 24) }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * d
        color = Color.rgb(120, 170, 230)
    }
    private val hand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * d
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(cx, cy) - ring.strokeWidth

        canvas.drawCircle(cx, cy, r, fill)
        canvas.drawCircle(cx, cy, r, ring)

        val cal = java.util.Calendar.getInstance()
        val minutes = cal.get(java.util.Calendar.MINUTE) + cal.get(java.util.Calendar.SECOND) / 60f
        val hours = cal.get(java.util.Calendar.HOUR) + minutes / 60f

        drawHand(canvas, cx, cy, r * 0.5f, hours * 30f)
        drawHand(canvas, cx, cy, r * 0.78f, minutes * 6f)
    }

    private fun drawHand(canvas: Canvas, cx: Float, cy: Float, length: Float, degrees: Float) {
        val rad = Math.toRadians(degrees.toDouble())
        canvas.drawLine(
            cx, cy,
            cx + (length * Math.sin(rad)).toFloat(),
            cy - (length * Math.cos(rad)).toFloat(),
            hand
        )
    }
}

/** Four thin vertical sliders: battery, RAM, storage, volume. */
class StatsView(context: Context) : View(context) {
    var values = floatArrayOf(0f, 0f, 0f, 0f)
    private val d = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(32, 44, 58)
        strokeCap = Paint.Cap.ROUND
    }
    private val fills = intArrayOf(
        Color.rgb(110, 150, 230),
        Color.rgb(190, 90, 230),
        Color.rgb(60, 190, 190),
        Color.rgb(110, 230, 160)
    ).map { c ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = c
            strokeCap = Paint.Cap.ROUND
        }
    }

    override fun onDraw(canvas: Canvas) {
        val knob = 4.5f * d
        val lineW = 3f * d
        track.strokeWidth = lineW
        val top = knob
        val bottom = height - knob

        values.forEachIndexed { i, v ->
            val cx = width * (i + 0.5f) / values.size
            val f = v.coerceIn(0f, 1f)
            val fillTop = bottom - (bottom - top) * f
            val paint = fills[i % fills.size]
            paint.strokeWidth = lineW

            canvas.drawLine(cx, top, cx, bottom, track)
            canvas.drawLine(cx, fillTop, cx, bottom, paint)
            canvas.drawCircle(cx, fillTop, knob, paint)
        }
    }
}
