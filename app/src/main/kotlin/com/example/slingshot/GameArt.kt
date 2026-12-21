package com.example.slingshot

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import java.util.Calendar

/**
 * All of Boo's art, drawn with Canvas (no emoji, no image files).
 * Every piece is authored in a 100 x 100 box and scaled to whatever size is asked for;
 * floor items stand on y = 92.
 */
object GameArt {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val path2 = Path()
    private val r = RectF()
    private val bodyShader: Shader by lazy {
        LinearGradient(0f, 20f, 0f, 92f, Color.WHITE, Color.rgb(201, 207, 240), Shader.TileMode.CLAMP)
    }
    private val INK = Color.rgb(30, 34, 58)
    private val WOOD = Color.rgb(120, 84, 56)

    // ---------- tiny drawing helpers ----------

    private fun fill(color: Int) {
        p.style = Paint.Style.FILL
        p.shader = null
        p.color = color
    }

    private fun stroke(color: Int, w: Float) {
        p.style = Paint.Style.STROKE
        p.shader = null
        p.color = color
        p.strokeWidth = w
        p.strokeCap = Paint.Cap.ROUND
    }

    private fun shade(color: Int, f: Float): Int = Color.rgb(
        (Color.red(color) * f).toInt().coerceIn(0, 255),
        (Color.green(color) * f).toInt().coerceIn(0, 255),
        (Color.blue(color) * f).toInt().coerceIn(0, 255)
    )

    private fun alpha(color: Int, a: Int): Int = Color.argb(a.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun rbox(c: Canvas, l: Float, t: Float, rt: Float, b: Float, rad: Float, color: Int) {
        fill(color)
        r.set(l, t, rt, b)
        c.drawRoundRect(r, rad, rad, p)
    }

    private fun oval(c: Canvas, l: Float, t: Float, rt: Float, b: Float, color: Int) {
        fill(color)
        r.set(l, t, rt, b)
        c.drawOval(r, p)
    }

    private fun dot(c: Canvas, x: Float, y: Float, rad: Float, color: Int) {
        fill(color)
        c.drawCircle(x, y, rad, p)
    }

    private fun line(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, w: Float) {
        stroke(color, w)
        c.drawLine(x0, y0, x1, y1, p)
    }

    private fun poly(c: Canvas, color: Int, vararg pts: Float) {
        fill(color)
        path.reset()
        path.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) {
            path.lineTo(pts[i], pts[i + 1])
            i += 2
        }
        path.close()
        c.drawPath(path, p)
    }

    private fun sparkle(c: Canvas, x: Float, y: Float, s: Float, color: Int) {
        poly(
            c, color,
            x, y - s, x + s * 0.3f, y - s * 0.3f, x + s, y, x + s * 0.3f, y + s * 0.3f,
            x, y + s, x - s * 0.3f, y + s * 0.3f, x - s, y, x - s * 0.3f, y - s * 0.3f
        )
    }

    // ---------- entry point ----------

    fun draw(
        c: Canvas, id: String, cx: Float, cy: Float, size: Float,
        t: Long = 0L, accent: Int = Color.rgb(105, 220, 195), stage: Int = 0
    ) {
        c.save()
        c.translate(cx - size / 2f, cy - size / 2f)
        c.scale(size / 100f, size / 100f)
        if (id.startsWith("boss_")) {
            boss(c, id.substring(5).toIntOrNull() ?: 0, t)
        } else {
            when (id) {
                "boo" -> boo(c, t, accent, stage)
                "hat_cap" -> hatCap(c)
                "hat_top" -> hatTop(c)
                "hat_grad" -> hatGrad(c)
                "hat_crown" -> hatCrown(c)
                "wall_paint" -> wallPaint(c)
                "wall_clock" -> wallClock(c, accent)
                "wall_window" -> wallPorthole(c, t)
                "wall_moon" -> wallMoon(c, t)
                "left_plant" -> plant(c, t)
                "left_candle" -> candle(c, t)
                "left_books" -> books(c)
                "left_guitar" -> guitar(c)
                "right_couch" -> couch(c, accent)
                "right_desk" -> desk(c, t, accent)
                "right_bed" -> bed(c, accent)
                "right_game" -> arcade(c, t, accent)
                "front_coffee" -> coffee(c, t)
                "front_shroom" -> mushroom(c)
                "front_turtle" -> turtle(c)
                "front_cat" -> cat(c, t)
                "flame" -> flame(c)
                "gem" -> gem(c, accent)
            }
        }
        c.restore()
    }

    // ---------- Boo ----------

    private fun boo(c: Canvas, t: Long, accent: Int, stage: Int) {
        val wave = Math.sin(t / 300.0).toFloat()

        if (stage >= 3) {
            stroke(Color.rgb(255, 214, 120), 2.2f)
            r.set(36f, 4f, 64f, 13f)
            c.drawOval(r, p)
        }
        if (stage >= 2) {
            for (k in 0..1) {
                val a = t / 700.0 + k * Math.PI
                val ox = 50f + 42f * Math.cos(a).toFloat()
                val oy = 50f + 14f * Math.sin(a).toFloat()
                dot(c, ox, oy, 5f, alpha(accent, 80))
                dot(c, ox, oy, 2.5f, accent)
            }
        }

        // arms (behind the body)
        c.save()
        c.rotate(-18f + 12f * wave, 24f, 62f)
        oval(c, 10f, 57f, 26f, 68f, Color.rgb(236, 238, 252))
        c.restore()
        c.save()
        c.rotate(18f - 12f * wave, 76f, 62f)
        oval(c, 74f, 57f, 90f, 68f, Color.rgb(236, 238, 252))
        c.restore()

        // body with a rippling hem
        val a1 = 2f * Math.sin(t / 260.0).toFloat()
        val a2 = 2f * Math.sin(t / 260.0 + 2.0).toFloat()
        val a3 = 2f * Math.sin(t / 260.0 + 4.0).toFloat()
        path.reset()
        path.moveTo(22f, 82f)
        path.lineTo(22f, 48f)
        r.set(22f, 20f, 78f, 76f)
        path.arcTo(r, 180f, 180f)
        path.lineTo(78f, 82f)
        path.quadTo(69f, 97f + a1, 59.3f, 82f)
        path.quadTo(50f, 97f + a2, 40.7f, 82f)
        path.quadTo(31f, 97f + a3, 22f, 82f)
        path.close()
        p.style = Paint.Style.FILL
        p.shader = bodyShader
        c.drawPath(path, p)
        p.shader = null
        stroke(Color.argb(120, 170, 178, 225), 1.2f)
        c.drawPath(path, p)

        // tuft of power (grows in at stage 1)
        if (stage >= 1) poly(c, alpha(accent, 230), 45f, 22f, 50f, 7f, 55f, 22f)

        // face
        val blink = (t % 3600L) < 140L
        val ry = if (blink) 1f else 6.5f
        oval(c, 35.5f, 48f - ry, 44.5f, 48f + ry, INK)
        oval(c, 55.5f, 48f - ry, 64.5f, 48f + ry, INK)
        if (!blink) {
            dot(c, 38.5f, 45.5f, 1.7f, Color.WHITE)
            dot(c, 58.5f, 45.5f, 1.7f, Color.WHITE)
        }
        dot(c, 32f, 58f, 4f, Color.argb(95, 255, 140, 170))
        dot(c, 68f, 58f, 4f, Color.argb(95, 255, 140, 170))
        stroke(INK, 1.7f)
        r.set(44.5f, 53f, 55.5f, 63f)
        c.drawArc(r, 20f, 140f, false, p)
    }

    // ---------- hats (bottom of each sits at about y = 90) ----------

    private fun hatCap(c: Canvas) {
        val blue = Color.rgb(64, 120, 220)
        fill(blue)
        r.set(18f, 50f, 82f, 130f)
        c.drawArc(r, 180f, 180f, true, p)
        rbox(c, 56f, 84f, 98f, 92f, 4f, shade(blue, 0.75f))
        line(c, 50f, 51f, 50f, 88f, Color.argb(70, 0, 0, 0), 1.2f)
        dot(c, 50f, 51f, 3f, shade(blue, 0.8f))
        line(c, 26f, 70f, 36f, 58f, Color.argb(60, 255, 255, 255), 2f)
    }

    private fun hatTop(c: Canvas) {
        oval(c, 14f, 82f, 86f, 97f, Color.rgb(24, 24, 30))
        rbox(c, 28f, 22f, 72f, 90f, 3f, Color.rgb(32, 32, 40))
        oval(c, 28f, 17f, 72f, 29f, Color.rgb(48, 48, 58))
        rbox(c, 28f, 68f, 72f, 79f, 1f, Color.rgb(200, 60, 70))
        line(c, 34f, 30f, 34f, 64f, Color.argb(40, 255, 255, 255), 2f)
    }

    private fun hatGrad(c: Canvas) {
        rbox(c, 30f, 60f, 70f, 90f, 7f, Color.rgb(34, 34, 46))
        poly(c, Color.rgb(46, 46, 62), 50f, 34f, 96f, 52f, 50f, 70f, 4f, 52f)
        poly(c, Color.argb(60, 255, 255, 255), 50f, 34f, 96f, 52f, 50f, 52f)
        line(c, 50f, 52f, 88f, 57f, Color.rgb(240, 200, 100), 1.8f)
        line(c, 88f, 57f, 88f, 76f, Color.rgb(240, 200, 100), 1.8f)
        dot(c, 88f, 78f, 3.4f, Color.rgb(240, 200, 100))
        dot(c, 50f, 52f, 2.4f, Color.rgb(240, 200, 100))
    }

    private fun hatCrown(c: Canvas) {
        val gold = Color.rgb(240, 200, 100)
        poly(c, gold, 20f, 86f, 15f, 38f, 34f, 60f, 50f, 28f, 66f, 60f, 85f, 38f, 80f, 86f)
        rbox(c, 19f, 80f, 81f, 93f, 3f, Color.rgb(220, 168, 62))
        dot(c, 15f, 37f, 3.4f, Color.rgb(255, 230, 150))
        dot(c, 50f, 26f, 3.4f, Color.rgb(255, 230, 150))
        dot(c, 85f, 37f, 3.4f, Color.rgb(255, 230, 150))
        dot(c, 50f, 86.5f, 3.4f, Color.rgb(230, 70, 90))
        dot(c, 33f, 86.5f, 2.6f, Color.rgb(80, 150, 240))
        dot(c, 67f, 86.5f, 2.6f, Color.rgb(90, 210, 130))
    }

    // ---------- wall ----------

    private fun wallPaint(c: Canvas) {
        line(c, 50f, 12f, 24f, 22f, Color.argb(150, 200, 200, 200), 1f)
        line(c, 50f, 12f, 76f, 22f, Color.argb(150, 200, 200, 200), 1f)
        dot(c, 50f, 12f, 2f, Color.rgb(190, 190, 200))
        rbox(c, 12f, 20f, 88f, 84f, 3f, WOOD)
        c.save()
        r.set(18f, 26f, 82f, 78f)
        c.clipRect(r)
        fill(Color.rgb(122, 176, 226))
        c.drawRect(r, p)
        dot(c, 66f, 40f, 6.5f, Color.rgb(255, 224, 140))
        poly(c, Color.rgb(96, 106, 148), 28f, 78f, 52f, 40f, 76f, 78f)
        poly(c, Color.WHITE, 52f, 40f, 45f, 52f, 59f, 52f)
        poly(c, Color.rgb(72, 140, 104), 14f, 80f, 44f, 60f, 86f, 80f)
        c.restore()
    }

    private fun wallClock(c: Canvas, accent: Int) {
        val cal = Calendar.getInstance()
        val h = cal.get(Calendar.HOUR) % 12
        val m = cal.get(Calendar.MINUTE)
        val s = cal.get(Calendar.SECOND)
        dot(c, 50f, 50f, 40f, WOOD)
        dot(c, 50f, 50f, 34f, Color.rgb(246, 240, 225))
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0)
            val major = i % 3 == 0
            val r0 = if (major) 26f else 28.5f
            line(
                c, 50f + r0 * Math.sin(a).toFloat(), 50f - r0 * Math.cos(a).toFloat(),
                50f + 31f * Math.sin(a).toFloat(), 50f - 31f * Math.cos(a).toFloat(),
                INK, if (major) 2f else 1.2f
            )
        }
        fun hand(deg: Float, len: Float, w: Float, col: Int) {
            val a = Math.toRadians(deg.toDouble())
            line(c, 50f, 50f, 50f + len * Math.sin(a).toFloat(), 50f - len * Math.cos(a).toFloat(), col, w)
        }
        hand((h + m / 60f) * 30f, 16f, 3f, INK)
        hand(m * 6f, 24f, 2f, INK)
        hand(s * 6f, 26f, 1f, accent)
        dot(c, 50f, 50f, 2.4f, INK)
    }

    private fun wallPorthole(c: Canvas, t: Long) {
        dot(c, 50f, 50f, 40f, WOOD)
        dot(c, 50f, 50f, 33f, Color.rgb(16, 26, 62))
        val tw = (140 + 100 * Math.sin(t / 500.0)).toInt()
        dot(c, 38f, 36f, 1.4f, Color.argb(tw, 255, 255, 255))
        dot(c, 62f, 62f, 1.2f, Color.argb(tw, 255, 255, 255))
        dot(c, 66f, 34f, 1.1f, Color.argb(255 - tw / 2, 255, 255, 255))
        dot(c, 34f, 64f, 1.1f, Color.argb(tw, 255, 255, 255))
        path.reset()
        path.addCircle(52f, 46f, 11f, Path.Direction.CW)
        path2.reset()
        path2.addCircle(57f, 42f, 10f, Path.Direction.CW)
        path.op(path2, Path.Op.DIFFERENCE)
        fill(Color.rgb(246, 238, 200))
        c.drawPath(path, p)
        line(c, 50f, 17f, 50f, 83f, WOOD, 3f)
        line(c, 17f, 50f, 83f, 50f, WOOD, 3f)
        stroke(shade(WOOD, 1.2f), 2f)
        c.drawCircle(50f, 50f, 33f, p)
    }

    private fun wallMoon(c: Canvas, t: Long) {
        line(c, 50f, 0f, 50f, 24f, Color.argb(160, 210, 210, 220), 1f)
        dot(c, 50f, 54f, 38f, Color.argb(28, 255, 240, 190))
        path.reset()
        path.addCircle(50f, 56f, 28f, Path.Direction.CW)
        path2.reset()
        path2.addCircle(63f, 48f, 24f, Path.Direction.CW)
        path.op(path2, Path.Op.DIFFERENCE)
        fill(Color.rgb(250, 240, 200))
        c.drawPath(path, p)
        val tw = (170 + 85 * Math.sin(t / 420.0)).toInt()
        sparkle(c, 76f, 30f, 6f, Color.argb(tw, 255, 245, 200))
        sparkle(c, 82f, 62f, 4f, Color.argb(255 - tw / 3, 255, 245, 200))
        sparkle(c, 24f, 34f, 3.5f, Color.argb(tw, 255, 245, 200))
    }

    // ---------- left corner ----------

    private fun plant(c: Canvas, t: Long) {
        val sway = 4f * Math.sin(t / 900.0).toFloat()
        val greens = intArrayOf(
            Color.rgb(70, 160, 96), Color.rgb(96, 190, 110), Color.rgb(54, 140, 86),
            Color.rgb(110, 200, 120), Color.rgb(64, 150, 92)
        )
        val angles = floatArrayOf(-52f, -26f, 0f, 26f, 52f)
        val lens = floatArrayOf(32f, 40f, 48f, 38f, 30f)
        for (i in 0 until 5) {
            c.save()
            c.rotate(angles[i] + sway * (0.5f + i * 0.2f), 50f, 66f)
            oval(c, 44f, 66f - lens[i], 56f, 66f, greens[i])
            line(c, 50f, 66f, 50f, 66f - lens[i] * 0.8f, Color.argb(60, 0, 0, 0), 0.8f)
            c.restore()
        }
        poly(c, Color.rgb(196, 112, 76), 30f, 66f, 70f, 66f, 64f, 92f, 36f, 92f)
        rbox(c, 27f, 60f, 73f, 70f, 3f, Color.rgb(216, 132, 92))
        line(c, 36f, 76f, 41f, 88f, Color.argb(50, 255, 255, 255), 2f)
    }

    private fun candle(c: Canvas, t: Long) {
        oval(c, 22f, 82f, 78f, 95f, Color.rgb(116, 104, 94))
        oval(c, 26f, 80f, 74f, 90f, Color.rgb(146, 132, 120))
        rbox(c, 42f, 46f, 58f, 88f, 3f, Color.rgb(246, 238, 218))
        rbox(c, 42f, 46f, 47f, 88f, 2f, Color.argb(40, 0, 0, 0))
        oval(c, 42f, 43f, 58f, 51f, Color.rgb(252, 246, 230))
        line(c, 50f, 46f, 50f, 40f, INK, 1.4f)
        val flick = 1f + 0.14f * Math.sin(t / 90.0).toFloat()
        c.save()
        c.translate(50f, 41f)
        c.scale(1f, flick)
        oval(c, -6.5f, -24f, 6.5f, 2f, Color.rgb(255, 170, 60))
        oval(c, -3.4f, -16f, 3.4f, 1.5f, Color.rgb(255, 236, 150))
        c.restore()
    }

    private fun books(c: Canvas) {
        rbox(c, 12f, 70f, 88f, 92f, 3f, Color.rgb(176, 78, 92))
        rbox(c, 18f, 50f, 82f, 70f, 3f, Color.rgb(78, 128, 176))
        c.save()
        c.rotate(-5f, 50f, 50f)
        rbox(c, 28f, 30f, 72f, 50f, 3f, Color.rgb(96, 160, 110))
        c.restore()
        line(c, 22f, 74f, 22f, 88f, Color.argb(90, 255, 255, 255), 1.6f)
        line(c, 28f, 74f, 28f, 88f, Color.argb(60, 255, 255, 255), 1f)
        line(c, 26f, 54f, 26f, 66f, Color.argb(90, 255, 255, 255), 1.6f)
        line(c, 80f, 74f, 80f, 88f, Color.argb(70, 255, 240, 220), 2.4f)
    }

    private fun guitar(c: Canvas) {
        c.save()
        c.rotate(-14f, 50f, 60f)
        rbox(c, 46f, 6f, 54f, 58f, 1.5f, Color.rgb(116, 80, 50))
        rbox(c, 44f, 0f, 56f, 13f, 2f, Color.rgb(74, 48, 32))
        val amber = Color.rgb(198, 126, 62)
        oval(c, 30f, 42f, 70f, 72f, amber)
        oval(c, 23f, 56f, 77f, 94f, amber)
        oval(c, 30f, 60f, 50f, 78f, Color.argb(50, 255, 255, 255))
        dot(c, 50f, 66f, 7.5f, Color.rgb(40, 26, 20))
        stroke(Color.rgb(232, 192, 132), 1.6f)
        c.drawCircle(50f, 66f, 9.5f, p)
        rbox(c, 40f, 80f, 60f, 84f, 1f, Color.rgb(70, 44, 30))
        line(c, 48.5f, 14f, 48.5f, 82f, Color.argb(190, 245, 245, 245), 0.6f)
        line(c, 51.5f, 14f, 51.5f, 82f, Color.argb(190, 245, 245, 245), 0.6f)
        c.restore()
    }

    // ---------- right corner ----------

    private fun couch(c: Canvas, accent: Int) {
        val base = shade(accent, 0.55f)
        rbox(c, 14f, 86f, 20f, 95f, 1f, Color.rgb(60, 40, 30))
        rbox(c, 80f, 86f, 86f, 95f, 1f, Color.rgb(60, 40, 30))
        rbox(c, 14f, 30f, 86f, 68f, 11f, base)
        rbox(c, 18f, 60f, 82f, 86f, 6f, shade(accent, 0.75f))
        rbox(c, 5f, 48f, 24f, 88f, 9f, shade(accent, 0.62f))
        rbox(c, 76f, 48f, 95f, 88f, 9f, shade(accent, 0.62f))
        line(c, 50f, 63f, 50f, 84f, Color.argb(70, 0, 0, 0), 1.2f)
        line(c, 22f, 38f, 78f, 38f, Color.argb(45, 255, 255, 255), 2f)
        rbox(c, 62f, 42f, 76f, 58f, 4f, Color.rgb(240, 200, 100))
    }

    private fun desk(c: Canvas, t: Long, accent: Int) {
        rbox(c, 12f, 68f, 18f, 94f, 1f, Color.rgb(100, 70, 48))
        rbox(c, 82f, 68f, 88f, 94f, 1f, Color.rgb(100, 70, 48))
        rbox(c, 60f, 68f, 82f, 88f, 2f, Color.rgb(120, 84, 56))
        dot(c, 71f, 78f, 1.8f, Color.rgb(230, 200, 150))
        rbox(c, 6f, 60f, 94f, 69f, 2f, Color.rgb(146, 102, 68))
        rbox(c, 46f, 50f, 54f, 61f, 1f, Color.rgb(40, 40, 50))
        rbox(c, 24f, 14f, 76f, 52f, 4f, Color.rgb(34, 36, 46))
        rbox(c, 28f, 18f, 72f, 48f, 2f, shade(accent, 0.45f))
        for (k in 0..3) {
            val wlen = 14f + ((k * 7) % 4) * 6f
            line(c, 33f, 24f + k * 6f, 33f + wlen, 24f + k * 6f, accent, 1.6f)
        }
        if ((t / 500L) % 2L == 0L) rbox(c, 33f, 42f, 37f, 45f, 0.5f, Color.WHITE)
        rbox(c, 32f, 57f, 68f, 61f, 1.5f, Color.rgb(64, 66, 82))
        rbox(c, 8f, 50f, 19f, 60f, 2f, Color.rgb(246, 246, 250))
    }

    private fun bed(c: Canvas, accent: Int) {
        rbox(c, 4f, 32f, 14f, 92f, 3f, Color.rgb(110, 76, 52))
        rbox(c, 6f, 70f, 94f, 87f, 3f, Color.rgb(130, 92, 62))
        rbox(c, 86f, 86f, 92f, 95f, 1f, Color.rgb(90, 62, 42))
        rbox(c, 8f, 86f, 14f, 95f, 1f, Color.rgb(90, 62, 42))
        rbox(c, 12f, 55f, 94f, 73f, 6f, Color.rgb(236, 238, 246))
        rbox(c, 40f, 55f, 94f, 75f, 6f, shade(accent, 0.7f))
        line(c, 40f, 63f, 94f, 63f, Color.argb(60, 255, 255, 255), 1.6f)
        oval(c, 16f, 46f, 42f, 62f, Color.WHITE)
        oval(c, 20f, 49f, 36f, 55f, Color.argb(40, 0, 0, 0))
    }

    private fun arcade(c: Canvas, t: Long, accent: Int) {
        val body = Color.rgb(58, 44, 110)
        poly(c, body, 26f, 94f, 26f, 14f, 36f, 3f, 64f, 3f, 74f, 14f, 74f, 94f)
        poly(c, shade(body, 1.25f), 26f, 94f, 26f, 14f, 32f, 8f, 32f, 94f)
        rbox(c, 34f, 7f, 66f, 15f, 2f, accent)
        rbox(c, 33f, 19f, 67f, 49f, 3f, Color.rgb(14, 14, 24))
        val frame = (t / 400L).toInt()
        for (gx in 0..7) {
            for (gy in 0..5) {
                if ((gx * 7 + gy * 13 + frame) % 5 == 0) {
                    rbox(c, 36f + gx * 3.7f, 22f + gy * 4.2f, 36f + gx * 3.7f + 3f, 22f + gy * 4.2f + 3.4f, 0.6f, accent)
                }
            }
        }
        poly(c, Color.rgb(84, 72, 140), 30f, 58f, 70f, 58f, 75f, 70f, 25f, 70f)
        line(c, 40f, 63f, 40f, 56f, Color.rgb(200, 200, 210), 1.6f)
        dot(c, 40f, 55f, 2.8f, Color.rgb(230, 70, 90))
        dot(c, 55f, 64f, 2.2f, Color.rgb(250, 210, 90))
        dot(c, 63f, 64f, 2.2f, Color.rgb(120, 200, 255))
        rbox(c, 45f, 76f, 55f, 86f, 1.5f, Color.rgb(20, 20, 30))
        rbox(c, 48f, 78f, 52f, 80f, 0.5f, Color.rgb(250, 210, 90))
    }

    // ---------- floor, front ----------

    private fun coffee(c: Canvas, t: Long) {
        oval(c, 16f, 84f, 84f, 96f, Color.rgb(228, 230, 238))
        stroke(Color.rgb(246, 246, 250), 5f)
        c.drawCircle(70f, 66f, 9f, p)
        rbox(c, 26f, 48f, 64f, 90f, 7f, Color.rgb(248, 248, 252))
        rbox(c, 26f, 48f, 33f, 90f, 5f, Color.argb(24, 0, 0, 0))
        oval(c, 28f, 47f, 62f, 57f, Color.rgb(86, 52, 34))
        for (k in 0..2) {
            val a = (0.5 + 0.5 * Math.sin(t / 400.0 + k)).toFloat()
            val x = 34f + k * 10f
            stroke(Color.argb((40 + 90 * a).toInt(), 255, 255, 255), 2f)
            path.reset()
            path.moveTo(x, 44f)
            path.quadTo(x - 5f + 3f * a, 34f, x, 26f - 3f * a)
            c.drawPath(path, p)
        }
    }

    private fun mushroom(c: Canvas) {
        rbox(c, 38f, 52f, 62f, 92f, 9f, Color.rgb(242, 232, 212))
        rbox(c, 38f, 52f, 46f, 92f, 6f, Color.argb(24, 0, 0, 0))
        rbox(c, 12f, 50f, 88f, 60f, 4f, Color.rgb(240, 222, 200))
        fill(Color.rgb(214, 64, 72))
        r.set(10f, 20f, 90f, 90f)
        c.drawArc(r, 180f, 180f, true, p)
        dot(c, 32f, 42f, 5.4f, Color.WHITE)
        dot(c, 54f, 32f, 4.4f, Color.WHITE)
        dot(c, 72f, 46f, 4.8f, Color.WHITE)
        dot(c, 44f, 49f, 2.8f, Color.WHITE)
        dot(c, 40f, 39f, 1.8f, Color.argb(120, 255, 255, 255))
    }

    private fun turtle(c: Canvas) {
        val skin = Color.rgb(130, 172, 100)
        oval(c, 22f, 80f, 40f, 94f, skin)
        oval(c, 54f, 80f, 74f, 94f, skin)
        poly(c, skin, 16f, 78f, 4f, 86f, 18f, 88f)
        oval(c, 68f, 62f, 90f, 80f, skin)
        dot(c, 86f, 68f, 9f, skin)
        dot(c, 89f, 66f, 1.8f, INK)
        stroke(INK, 1.2f)
        r.set(86f, 69f, 95f, 77f)
        c.drawArc(r, 10f, 100f, false, p)
        rbox(c, 14f, 68f, 82f, 84f, 6f, Color.rgb(222, 202, 152))
        fill(Color.rgb(96, 140, 80))
        r.set(14f, 30f, 82f, 108f)
        c.drawArc(r, 180f, 180f, true, p)
        stroke(Color.argb(100, 30, 60, 30), 1.6f)
        path.reset()
        for (i in 0..5) {
            val a = Math.toRadians(i * 60.0)
            val x = 48f + 11f * Math.cos(a).toFloat()
            val y = 52f + 9f * Math.sin(a).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            c.drawLine(48f + 11f * Math.cos(a).toFloat(), 52f + 9f * Math.sin(a).toFloat(), 48f + 24f * Math.cos(a).toFloat(), 52f + 19f * Math.sin(a).toFloat(), p)
        }
        path.close()
        c.drawPath(path, p)
    }

    private fun cat(c: Canvas, t: Long) {
        val fur = Color.rgb(70, 72, 92)
        val swish = 10f * Math.sin(t / 500.0).toFloat()
        stroke(fur, 7f)
        path.reset()
        path.moveTo(70f, 88f)
        path.quadTo(98f, 86f, 88f + swish, 56f)
        c.drawPath(path, p)
        oval(c, 28f, 50f, 72f, 95f, fur)
        oval(c, 41f, 66f, 59f, 92f, Color.rgb(214, 214, 226))
        poly(c, fur, 35f, 30f, 33f, 8f, 49f, 23f)
        poly(c, fur, 65f, 30f, 67f, 8f, 51f, 23f)
        poly(c, Color.rgb(240, 160, 176), 37f, 26f, 36f, 15f, 45f, 23f)
        poly(c, Color.rgb(240, 160, 176), 63f, 26f, 64f, 15f, 55f, 23f)
        dot(c, 50f, 41f, 17.5f, fur)
        val blink = (t % 4200L) < 150L
        val ey = if (blink) 0.8f else 4.2f
        oval(c, 38f, 38f - ey, 47f, 38f + ey, Color.rgb(170, 224, 120))
        oval(c, 53f, 38f - ey, 62f, 38f + ey, Color.rgb(170, 224, 120))
        if (!blink) {
            oval(c, 41.6f, 34f, 43.4f, 42f, INK)
            oval(c, 56.6f, 34f, 58.4f, 42f, INK)
        }
        poly(c, Color.rgb(240, 150, 170), 47.5f, 46f, 52.5f, 46f, 50f, 49f)
        line(c, 50f, 49f, 50f, 51.5f, Color.argb(200, 230, 230, 240), 0.8f)
        line(c, 36f, 47f, 24f, 45f, Color.argb(190, 232, 232, 242), 0.8f)
        line(c, 36f, 50f, 24f, 51f, Color.argb(190, 232, 232, 242), 0.8f)
        line(c, 64f, 47f, 76f, 45f, Color.argb(190, 232, 232, 242), 0.8f)
        line(c, 64f, 50f, 76f, 51f, Color.argb(190, 232, 232, 242), 0.8f)
        oval(c, 34f, 88f, 48f, 97f, Color.rgb(224, 224, 234))
        oval(c, 52f, 88f, 66f, 97f, Color.rgb(224, 224, 234))
    }

    // ---------- small icons ----------

    private fun flamePath() {
        path.reset()
        path.moveTo(50f, 6f)
        path.cubicTo(78f, 36f, 86f, 62f, 64f, 86f)
        path.quadTo(50f, 98f, 36f, 86f)
        path.cubicTo(14f, 62f, 24f, 38f, 50f, 6f)
        path.close()
    }

    private fun flame(c: Canvas) {
        flamePath()
        fill(Color.rgb(255, 140, 50))
        c.drawPath(path, p)
        c.save()
        c.translate(50f, 66f)
        c.scale(0.55f, 0.55f)
        c.translate(-50f, -66f)
        flamePath()
        fill(Color.rgb(255, 222, 120))
        c.drawPath(path, p)
        c.restore()
    }

    private fun gem(c: Canvas, accent: Int) {
        poly(c, accent, 50f, 8f, 86f, 36f, 70f, 90f, 30f, 90f, 14f, 36f)
        poly(c, shade(accent, 1.3f), 50f, 8f, 32f, 36f, 68f, 36f)
        poly(c, shade(accent, 0.8f), 14f, 36f, 32f, 36f, 50f, 90f, 30f, 90f)
        poly(c, shade(accent, 0.8f), 86f, 36f, 68f, 36f, 50f, 90f, 70f, 90f)
        stroke(Color.argb(110, 255, 255, 255), 1.4f)
        c.drawLine(14f, 36f, 86f, 36f, p)
    }

    // ---------- bosses ----------

    private fun boss(c: Canvas, kind: Int, t: Long) {
        when (kind) {
            0 -> { // imp
                poly(c, Color.rgb(250, 230, 200), 24f, 36f, 16f, 8f, 40f, 28f)
                poly(c, Color.rgb(250, 230, 200), 76f, 36f, 84f, 8f, 60f, 28f)
                dot(c, 50f, 58f, 33f, Color.rgb(214, 70, 70))
                oval(c, 30f, 70f, 70f, 90f, Color.rgb(228, 100, 96))
                oval(c, 32f, 44f, 46f, 58f, Color.WHITE)
                oval(c, 54f, 44f, 68f, 58f, Color.WHITE)
                dot(c, 41f, 52f, 3.6f, INK)
                dot(c, 59f, 52f, 3.6f, INK)
                line(c, 28f, 40f, 46f, 48f, INK, 3.6f)
                line(c, 72f, 40f, 54f, 48f, INK, 3.6f)
                rbox(c, 36f, 64f, 64f, 80f, 7f, Color.rgb(70, 20, 34))
                poly(c, Color.WHITE, 40f, 64f, 47f, 64f, 43.5f, 73f)
                poly(c, Color.WHITE, 53f, 64f, 60f, 64f, 56.5f, 73f)
            }
            1 -> { // pixel invader
                val rows = arrayOf(
                    "..#.....#..", "...#...#...", "..#######..", ".##.###.##.",
                    "###########", "#.#######.#", "#.#.....#.#", "...##.##..."
                )
                val shift = if ((t / 500L) % 2L == 0L) 0f else 2f
                for (y in rows.indices) {
                    for (x in 0 until 11) {
                        if (rows[y][x] == '#') {
                            val oy = if (y >= 6) shift else 0f
                            rbox(c, 6f + x * 8f, 20f + y * 8f + oy, 6f + x * 8f + 7.4f, 20f + y * 8f + 7.4f + oy, 1f, Color.rgb(96, 220, 120))
                        }
                    }
                }
                dot(c, 30f, 52f, 2.6f, Color.rgb(255, 80, 80))
                dot(c, 70f, 52f, 2.6f, Color.rgb(255, 80, 80))
            }
            2 -> { // dragon
                val purple = Color.rgb(140, 86, 200)
                poly(c, Color.rgb(240, 220, 180), 30f, 36f, 24f, 6f, 46f, 28f)
                poly(c, Color.rgb(240, 220, 180), 54f, 30f, 62f, 6f, 68f, 36f)
                dot(c, 46f, 58f, 30f, purple)
                rbox(c, 56f, 54f, 94f, 82f, 11f, Color.rgb(162, 106, 216))
                dot(c, 86f, 63f, 2.2f, INK)
                dot(c, 78f, 63f, 2.2f, INK)
                oval(c, 36f, 44f, 50f, 56f, Color.rgb(255, 226, 110))
                oval(c, 42f, 45f, 44.4f, 55f, INK)
                line(c, 32f, 42f, 52f, 48f, INK, 3f)
                poly(c, Color.WHITE, 62f, 82f, 67f, 82f, 64.5f, 90f)
                poly(c, Color.WHITE, 74f, 82f, 79f, 82f, 76.5f, 90f)
                poly(c, Color.WHITE, 86f, 82f, 91f, 82f, 88.5f, 89f)
                dot(c, 30f, 70f, 3.4f, Color.argb(70, 255, 255, 255))
                val puff = (t / 300L) % 3L
                dot(c, 96f, 56f - puff * 4f, 2.6f, Color.argb(120, 220, 220, 230))
            }
            3 -> { // squid
                val pink = Color.rgb(232, 110, 160)
                for (k in 0..3) {
                    val x0 = 28f + k * 15f
                    val sw = 6f * Math.sin(t / 300.0 + k).toFloat()
                    stroke(pink, 7f)
                    path.reset()
                    path.moveTo(x0, 66f)
                    path.quadTo(x0 + sw, 82f, x0 - sw * 0.5f, 94f)
                    c.drawPath(path, p)
                }
                oval(c, 18f, 6f, 82f, 78f, pink)
                oval(c, 30f, 14f, 52f, 28f, Color.argb(70, 255, 255, 255))
                dot(c, 40f, 44f, 10f, Color.WHITE)
                dot(c, 62f, 44f, 10f, Color.WHITE)
                dot(c, 41f, 46f, 5f, INK)
                dot(c, 61f, 46f, 5f, INK)
                line(c, 30f, 32f, 48f, 38f, INK, 3f)
                line(c, 72f, 32f, 54f, 38f, INK, 3f)
                dot(c, 50f, 66f, 2.4f, Color.rgb(190, 70, 120))
            }
            4 -> { // cyclops slime
                oval(c, 8f, 32f, 92f, 96f, Color.rgb(110, 200, 110))
                oval(c, 22f, 38f, 52f, 52f, Color.argb(90, 255, 255, 255))
                oval(c, 14f, 84f, 28f, 98f, Color.rgb(110, 200, 110))
                oval(c, 70f, 86f, 86f, 99f, Color.rgb(110, 200, 110))
                dot(c, 50f, 58f, 17f, Color.WHITE)
                dot(c, 50f, 60f, 9f, Color.rgb(210, 60, 70))
                dot(c, 50f, 60f, 4f, INK)
                dot(c, 47f, 56f, 1.8f, Color.WHITE)
                line(c, 30f, 38f, 68f, 44f, Color.rgb(60, 120, 60), 3f)
                stroke(Color.rgb(50, 110, 56), 2f)
                r.set(36f, 74f, 64f, 90f)
                c.drawArc(r, 200f, 140f, false, p)
            }
            5 -> { // robot
                val on = (t / 400L) % 2L == 0L
                line(c, 50f, 6f, 50f, 22f, Color.rgb(140, 148, 164), 3f)
                dot(c, 50f, 6f, 4.4f, if (on) Color.rgb(255, 80, 80) else Color.rgb(120, 40, 44))
                rbox(c, 10f, 40f, 20f, 58f, 3f, Color.rgb(120, 128, 146))
                rbox(c, 80f, 40f, 90f, 58f, 3f, Color.rgb(120, 128, 146))
                rbox(c, 18f, 20f, 82f, 76f, 9f, Color.rgb(150, 160, 178))
                rbox(c, 18f, 20f, 26f, 76f, 6f, Color.argb(40, 255, 255, 255))
                rbox(c, 26f, 34f, 74f, 54f, 7f, Color.rgb(22, 26, 38))
                val sx = 30f + 28f * (0.5f + 0.5f * Math.sin(t / 600.0).toFloat())
                rbox(c, sx, 40f, sx + 12f, 48f, 2f, Color.rgb(255, 84, 84))
                for (k in 0..4) line(c, 32f + k * 9f, 61f, 32f + k * 9f, 70f, Color.rgb(50, 56, 72), 2.4f)
                dot(c, 24f, 26f, 1.8f, Color.rgb(90, 98, 116))
                dot(c, 76f, 26f, 1.8f, Color.rgb(90, 98, 116))
            }
            else -> { // dino
                val teal = Color.rgb(80, 190, 170)
                poly(c, Color.rgb(230, 150, 70), 26f, 36f, 32f, 16f, 40f, 34f)
                poly(c, Color.rgb(230, 150, 70), 42f, 32f, 48f, 12f, 56f, 32f)
                poly(c, Color.rgb(230, 150, 70), 58f, 32f, 64f, 14f, 70f, 36f)
                rbox(c, 16f, 30f, 78f, 82f, 19f, teal)
                rbox(c, 58f, 50f, 95f, 82f, 11f, Color.rgb(100, 208, 188))
                rbox(c, 24f, 70f, 90f, 86f, 6f, Color.rgb(236, 228, 190))
                dot(c, 89f, 58f, 2f, INK)
                dot(c, 47f, 48f, 7.5f, Color.WHITE)
                dot(c, 49f, 49f, 3.6f, INK)
                line(c, 38f, 38f, 56f, 43f, INK, 3f)
                poly(c, Color.WHITE, 62f, 80f, 67f, 80f, 64.5f, 87f)
                poly(c, Color.WHITE, 74f, 80f, 79f, 80f, 76.5f, 87f)
                poly(c, Color.WHITE, 86f, 80f, 91f, 80f, 88.5f, 86f)
            }
        }
    }
}

/** A view that draws one piece of [GameArt]. Static icons (animated = false) cost nothing per frame. */
class GameIcon(ctx: Context, var art: String, private val animated: Boolean = true) : View(ctx) {
    private val accent = Theme.accent(ctx.getSharedPreferences("astral", Context.MODE_PRIVATE))
    private val stage = Game.stage(ctx)

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height).toFloat()
        if (s <= 0f) return
        val t = if (animated) SystemClock.uptimeMillis() else 0L
        val bob = if (animated && art == "boo") (Math.sin(t / 450.0) * s * 0.03).toFloat() else 0f
        GameArt.draw(c, art, width / 2f, height / 2f + bob, s, t, accent, stage)
        if (animated) postInvalidateDelayed(70L) // ~14 fps is plenty for small icons
    }
}
