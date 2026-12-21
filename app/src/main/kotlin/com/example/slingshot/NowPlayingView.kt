package com.example.slingshot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import java.util.Random

/**
 * Now-playing card: a scanlined panel with a cava-style spectrum, the art, a segmented
 * progress bar and transport buttons. The spectrum is simulated: it moves only while
 * playing, with bass hits and decaying peak caps. It is not a real audio analysis.
 */
class NowPlayingView(
    ctx: Context,
    private val accent: () -> Int,
    private val onToggle: () -> Unit,
    private val onPrev: () -> Unit,
    private val onNext: () -> Unit
) : LinearLayout(ctx) {

    class State(
        val active: Boolean,
        val title: String,
        val artist: String,
        val source: String,
        val art: Bitmap?,
        val playing: Boolean,
        val positionMs: Long,
        val durationMs: Long
    )

    private val d = ctx.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()
    private val mono = Typeface.MONOSPACE
    private val muted = Color.rgb(140, 153, 170)
    private val light = Color.rgb(200, 210, 220)

    private val sourceText = TextView(ctx).apply {
        textSize = 9f
        letterSpacing = 0.14f
        typeface = mono
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(muted)
    }
    private val pulse = PulseDot(ctx) { accent() }
    private val titleText = TextView(ctx).apply {
        textSize = 14f
        typeface = Typeface.create(mono, Typeface.BOLD)
        setTextColor(Color.WHITE)
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }
    private val artistText = TextView(ctx).apply {
        textSize = 10f
        typeface = mono
        setTextColor(light)
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }
    private val artImage = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val artGlyph = TextView(ctx).apply {
        text = "♪"
        textSize = 22f
        gravity = Gravity.CENTER
        setTextColor(accent())
    }
    private val artFrame = FrameLayout(ctx).apply {
        clipToOutline = true
        background = GradientDrawable().apply {
            setColor(Color.rgb(10, 16, 20))
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), accent())
        }
        addView(artGlyph, FrameLayout.LayoutParams(-1, -1))
        addView(artImage, FrameLayout.LayoutParams(-1, -1))
    }
    private val cava = CavaView(ctx) { accent() }
    private val seek = SegmentBar(ctx) { accent() }
    private val timeLeft = TextView(ctx).apply { textSize = 9f; typeface = mono; setTextColor(muted) }
    private val timeRight = TextView(ctx).apply {
        textSize = 9f
        typeface = mono
        setTextColor(muted)
        gravity = Gravity.END
    }
    private val prevBtn = IconView(ctx, IconView.PREV, light).apply { setOnClickListener { onPrev() } }
    private val playBtn = IconView(ctx, IconView.PLAY_RING, accent()).apply { setOnClickListener { onToggle() } }
    private val nextBtn = IconView(ctx, IconView.NEXT, light).apply { setOnClickListener { onNext() } }

    init {
        orientation = VERTICAL
        setPadding(dp(14), dp(12), dp(14), dp(12))
        elevation = dp(10).toFloat()
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(mixWith(accent(), 0.18f), Color.rgb(7, 12, 16))
        ).apply { cornerRadius = dp(16).toFloat() }

        // header: pulse + "NOW PLAYING" ... source app
        val head = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(pulse, LayoutParams(dp(7), dp(7)))
        head.addView(TextView(context).apply {
            text = "  NOW PLAYING"
            textSize = 9f
            letterSpacing = 0.14f
            typeface = mono
            setTextColor(accent())
        })
        head.addView(sourceText, LayoutParams(0, -2, 1f).apply { leftMargin = dp(8) })
        addView(head)

        addView(titleText, LayoutParams(-1, -2).apply { topMargin = dp(8) })
        addView(artistText, LayoutParams(-1, -2).apply { topMargin = dp(2) })

        // art + spectrum
        val middle = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        middle.addView(artFrame, LayoutParams(dp(56), dp(56)))
        middle.addView(cava, LayoutParams(0, dp(56), 1f).apply { leftMargin = dp(10) })
        addView(middle, LayoutParams(-1, -2).apply { topMargin = dp(10) })

        addView(seek, LayoutParams(-1, dp(10)).apply { topMargin = dp(10) })
        val times = LinearLayout(context).apply { orientation = HORIZONTAL }
        times.addView(timeLeft, LayoutParams(0, -2, 1f))
        times.addView(timeRight, LayoutParams(0, -2, 1f))
        addView(times, LayoutParams(-1, -2).apply { topMargin = dp(3) })

        val transport = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
        }
        transport.addView(prevBtn, LayoutParams(dp(30), dp(30)))
        transport.addView(playBtn, LayoutParams(dp(40), dp(40)).apply { leftMargin = dp(26); rightMargin = dp(26) })
        transport.addView(nextBtn, LayoutParams(dp(30), dp(30)))
        addView(transport, LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }

    fun render(s: State) {
        if (!s.active) {
            titleText.text = "Nothing playing"
            artistText.text = "Open a music app"
            sourceText.text = "IDLE"
        } else {
            titleText.text = s.title
            artistText.text = s.artist
            sourceText.text = s.source.uppercase(Locale.getDefault())
        }
        if (s.art != null) {
            artImage.setImageBitmap(s.art)
            artImage.visibility = View.VISIBLE
            artGlyph.visibility = View.GONE
        } else {
            artImage.setImageDrawable(null)
            artImage.visibility = View.GONE
            artGlyph.visibility = View.VISIBLE
        }
        playBtn.kind = if (s.playing) IconView.PAUSE_RING else IconView.PLAY_RING
        pulse.setPlaying(s.playing)
        cava.setPlaying(s.playing)
        seek.frac = if (s.durationMs > 0) s.positionMs.toFloat() / s.durationMs else 0f
        timeLeft.text = fmt(s.positionMs)
        timeRight.text = if (s.durationMs > 0) fmt(s.durationMs) else "--:--"
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        // scanlines over the whole card
        val p = Paint().apply { color = Color.argb(28, 0, 0, 0) }
        var y = 0f
        while (y < height) {
            canvas.drawRect(0f, y, width.toFloat(), y + d, p)
            y += dp(3).toFloat()
        }
    }

    private fun fmt(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    private fun mixWith(color: Int, amount: Float): Int = Color.rgb(
        (Color.red(color) * amount).toInt(),
        (Color.green(color) * amount).toInt(),
        (Color.blue(color) * amount).toInt()
    )
}

/** cava-style bars: fast attack, slow decay, bass hits harder, floating peak caps. */
class CavaView(ctx: Context, private val accent: () -> Int) : View(ctx) {
    private val bars = 24
    private val level = FloatArray(bars)
    private val target = FloatArray(bars)
    private val peak = FloatArray(bars)
    private val rnd = Random()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cap = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint().apply { color = Color.argb(22, 255, 255, 255) }
    private var playing = false
    private var lastFrame = 0L

    fun setPlaying(p: Boolean) {
        if (playing == p) return
        playing = p
        postInvalidateOnAnimation()
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame).coerceAtMost(64L)) / 1000f
        lastFrame = now

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // faint horizontal grid like a spectrum analyser
        for (k in 1..3) c.drawLine(0f, h * k / 4f, w, h * k / 4f, grid)

        val gap = w / bars
        val barW = gap * 0.62f
        val base = accent()
        val top = blend(base, Color.WHITE, 0.35f)
        val bottom = blend(base, Color.BLACK, 0.55f)
        val gradient = LinearGradient(0f, 0f, 0f, h, top, bottom, Shader.TileMode.CLAMP)
        fill.shader = gradient
        cap.color = top

        var moving = false
        for (i in 0 until bars) {
            val x = i / (bars - 1f)                         // 0 = bass, 1 = treble
            val envelope = 1f - 0.55f * x                   // lows are louder
            if (playing) {
                // random retargets, more often on the bass bars: reads as beats, not noise
                val chance = dt * (14f - 8f * x)
                if (rnd.nextFloat() < chance) {
                    target[i] = (0.25f + rnd.nextFloat() * 0.75f) * envelope
                }
            } else {
                target[i] = 0.04f
            }
            val rising = target[i] > level[i]
            val speed = if (rising) 22f else 5f              // fast attack, slow fall
            level[i] += (target[i] - level[i]) * (dt * speed).coerceAtMost(1f)
            peak[i] = if (level[i] > peak[i]) level[i] else (peak[i] - dt * 0.35f).coerceAtLeast(level[i])
            if (level[i] > 0.01f || peak[i] > 0.01f) moving = true

            val left = gap * i + (gap - barW) / 2f
            val barH = (level[i].coerceIn(0f, 1f) * h).coerceAtLeast(dp(2).toFloat())
            c.drawRoundRect(RectF(left, h - barH, left + barW, h), dp(2).toFloat(), dp(2).toFloat(), fill)

            val capY = h - peak[i].coerceIn(0f, 1f) * h - dp(3)
            if (peak[i] > level[i] + 0.02f) {
                c.drawRoundRect(RectF(left, capY, left + barW, capY + dp(2)), dp(1).toFloat(), dp(1).toFloat(), cap)
            }
        }
        if (moving || playing) postInvalidateOnAnimation()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
    )
}

/** Segmented progress: lit segments up to the playhead, the head segment brightest. */
class SegmentBar(ctx: Context, private val accent: () -> Int) : View(ctx) {
    var frac: Float = 0f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    private val segments = 40
    private val on = Paint(Paint.ANTI_ALIAS_FLAG)
    private val off = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(40, 255, 255, 255) }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val lit = (frac * segments).toInt()
        val gap = w / segments
        val seg = gap * 0.6f
        val r = h * 0.3f
        for (i in 0 until segments) {
            val x = i * gap
            val rect = RectF(x, h * 0.2f, x + seg, h * 0.8f)
            when {
                i == lit -> {
                    on.color = Color.WHITE
                    c.drawRoundRect(rect, r, r, on)
                }
                i < lit -> {
                    on.color = accent()
                    c.drawRoundRect(rect, r, r, on)
                }
                else -> c.drawRoundRect(rect, r, r, off)
            }
        }
    }
}

/** Little dot that pulses while something is playing. */
class PulseDot(ctx: Context, private val accent: () -> Int) : View(ctx) {
    private var playing = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setPlaying(on: Boolean) {
        if (playing == on) return
        playing = on
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) / 2f
        if (playing) {
            val t = (SystemClock.uptimeMillis() % 1200L) / 1200f
            val glow = 0.5f + 0.5f * kotlin.math.sin(t * 2f * Math.PI.toFloat())
            p.color = accent()
            p.alpha = (110 + 145 * glow).toInt()
            postInvalidateOnAnimation()
        } else {
            p.color = Color.rgb(90, 100, 110)
            p.alpha = 255
        }
        c.drawCircle(cx, cy, r, p)
    }
}
