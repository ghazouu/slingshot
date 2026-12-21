package com.example.slingshot

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Where a picture of size (bw, bh) lands on a view of size (vw, vh) for the given crop settings. */
class Fit(val w: Float, val h: Float, val tx: Float, val ty: Float)

fun fitFor(
    mode: Int, zoom: Float, panX: Float, panY: Float,
    vw: Float, vh: Float, bw: Float, bh: Float
): Fit {
    val sx: Float
    val sy: Float
    when (mode) {
        0 -> {
            val s = Math.max(vw / bw, vh / bh) * zoom
            sx = s
            sy = s
        }
        1 -> {
            val s = Math.min(vw / bw, vh / bh) * zoom
            sx = s
            sy = s
        }
        else -> {
            sx = (vw / bw) * zoom
            sy = (vh / bh) * zoom
        }
    }
    val w = bw * sx
    val h = bh * sy
    val ox = Math.max(0f, (w - vw) / 2f)
    val oy = Math.max(0f, (h - vh) / 2f)
    return Fit(w, h, (vw - w) / 2f + panX * ox, (vh - h) / 2f + panY * oy)
}

/** Draws a picture with the crop settings from its WallItem. Call invalidate() after changing the item. */
class CropView(ctx: Context, private val bitmap: Bitmap?, private val item: WallItem) : View(ctx) {
    override fun onDraw(c: Canvas) {
        val b = bitmap ?: return
        val vw = width.toFloat()
        val vh = height.toFloat()
        if (vw == 0f || vh == 0f) return
        val f = fitFor(item.mode, item.zoom, item.panX, item.panY, vw, vh, b.width.toFloat(), b.height.toFloat())
        val m = Matrix()
        m.setScale(f.w / b.width, f.h / b.height)
        m.postTranslate(f.tx, f.ty)
        c.drawBitmap(b, m, null)
    }
}

/** Two fingers swiping sideways: left = next wallpaper, right = previous. */
class TwoFingerSwipe(private val density: Float, private val onSwipe: (Int) -> Unit) {
    private var startX = 0f
    private var active = false
    private var fired = false

    fun feed(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (ev.pointerCount == 2) {
                    startX = centreX(ev)
                    active = true
                    fired = false
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (active && !fired && ev.pointerCount == 2) {
                    val dx = centreX(ev) - startX
                    if (Math.abs(dx) > 120f * density) {
                        fired = true
                        onSwipe(if (dx < 0) 1 else -1)
                    }
                }
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> active = false
        }
    }

    private fun centreX(ev: MotionEvent): Float = (ev.getX(0) + ev.getX(1)) / 2f
}

/**
 * Library screen: thumbnails of every wallpaper, tap to use one, long-press to crop or resize it.
 */
class WallpaperLibraryPanel(
    private val act: Activity,
    private val prefs: SharedPreferences,
    private val root: FrameLayout,
    private val wall: FakeWallpaper,
    private val onAdd: () -> Unit
) {
    private val d = act.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()
    private val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val design: Design get() = Design.of(prefs)
    private val accent: Int get() = design.accent ?: design.info
    private var overlay: FrameLayout? = null

    private val modeNames = listOf("FILL", "FIT", "STRETCH")

    fun show() {
        if (overlay != null) return
        val layer = FrameLayout(act).apply {
            setBackgroundColor(Color.argb(190, 0, 0, 0))
            alpha = 0f
            elevation = dp(40).toFloat()
            setOnClickListener { close() }
        }
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground(act, design)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            isClickable = true
        }

        val head = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(
            TextView(act).apply {
                text = "WALLPAPERS"
                textSize = 14f
                typeface = bold
                setTextColor(Color.WHITE)
                letterSpacing = 0.12f
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        head.addView(button("+ ADD") {
            close()
            onAdd()
        })
        head.addView(
            button("✕") { close() },
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }
        )
        card.addView(head)

        val lib = wall.library()
        val list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        if (lib.isEmpty()) {
            list.addView(TextView(act).apply {
                text = "No wallpapers yet. Tap + ADD."
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(design.muted)
                setPadding(0, dp(24), 0, 0)
            })
        }
        lib.chunked(3).forEachIndexed { rowIndex, chunk ->
            val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEachIndexed { col, item ->
                val index = rowIndex * 3 + col
                row.addView(cell(item, index), LinearLayout.LayoutParams(0, dp(120), 1f).apply {
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                })
            }
            repeat(3 - chunk.size) {
                row.addView(View(act), LinearLayout.LayoutParams(0, dp(120), 1f))
            }
            list.addView(row)
        }
        val scroll = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            addView(list)
        }
        card.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(10) })
        card.addView(TextView(act).apply {
            text = "TAP TO USE  ·  HOLD TO CROP OR RESIZE"
            textSize = 8.5f
            typeface = Typeface.MONOSPACE
            setTextColor(design.muted)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })

        layer.addView(
            card,
            FrameLayout.LayoutParams(-1, -1, Gravity.CENTER).apply { setMargins(dp(14), dp(60), dp(14), dp(60)) }
        )
        root.addView(layer, FrameLayout.LayoutParams(-1, -1))
        overlay = layer
        layer.animate().alpha(1f).setDuration(180).start()
    }

    fun close() {
        val layer = overlay ?: return
        overlay = null
        layer.animate().alpha(0f).setDuration(150).withEndAction { root.removeView(layer) }.start()
    }

    private fun cell(item: WallItem, index: Int): View {
        val active = index == wall.activeIndex()
        val box = FrameLayout(act).apply {
            background = GradientDrawable().apply {
                setColor(design.card)
                cornerRadius = dp(design.radius).toFloat()
                setStroke(dp(2), if (active) accent else design.muted)
            }
        }
        val img = ImageView(act).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        wall.thumbnail(item)?.let { img.setImageBitmap(it) }
        box.addView(img, FrameLayout.LayoutParams(-1, -1))
        box.addView(
            TextView(act).apply {
                text = "${index + 1}" + if (item.video) "  ▶" else ""
                textSize = 9f
                typeface = bold
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.argb(150, 0, 0, 0))
                setPadding(dp(5), dp(2), dp(5), dp(2))
            },
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START)
        )
        box.setOnClickListener {
            close()
            wall.setActive(index, 1)
        }
        box.setOnLongClickListener {
            openEditor(index, item)
            true
        }
        return box
    }

    private fun openEditor(index: Int, original: WallItem) {
        val item = original.copy()
        val picture = wall.fullPicture(original)
        val layer = FrameLayout(act).apply {
            setBackgroundColor(Color.argb(220, 0, 0, 0))
            elevation = dp(60).toFloat()
            alpha = 0f
        }
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBackground(act, design)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            isClickable = true
        }
        val preview = CropView(act, picture, item)
        card.addView(preview, LinearLayout.LayoutParams(-1, dp(320)))

        val info = TextView(act).apply {
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
        }
        fun refresh() {
            info.text = "${modeNames[item.mode]}  ·  ${(item.zoom * 100).toInt()}%  ·  " +
                "x ${"%.2f".format(item.panX)}  y ${"%.2f".format(item.panY)}"
            preview.invalidate()
            preview.foreground = android.graphics.drawable.ColorDrawable(FakeWallpaper.shadeFor(item.bright))
        }
        card.addView(info, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        card.addView(row(
            button("MODE") { item.mode = (item.mode + 1) % 3; refresh() },
            button("ZOOM +") { item.zoom = (item.zoom + 0.25f).coerceAtMost(3f); refresh() },
            button("ZOOM −") { item.zoom = (item.zoom - 0.25f).coerceAtLeast(1f); refresh() },
            button("RESET") {
                item.mode = 0; item.zoom = 1f; item.panX = 0f; item.panY = 0f; refresh()
            }
        ), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        card.addView(row(
            button("◀") { item.panX = (item.panX - 0.1f).coerceAtLeast(-1f); refresh() },
            button("▲") { item.panY = (item.panY - 0.1f).coerceAtLeast(-1f); refresh() },
            button("▼") { item.panY = (item.panY + 0.1f).coerceAtMost(1f); refresh() },
            button("▶") { item.panX = (item.panX + 0.1f).coerceAtMost(1f); refresh() }
        ), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        card.addView(row(
            button("THEME") { wall.themeDialog(item.theme) { chosen -> item.theme = chosen; refresh() } }
        ), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        card.addView(row(
            button("DARKER") { item.bright = (item.bright - 0.1f).coerceAtLeast(0.2f); refresh() },
            button("BRIGHTER") { item.bright = (item.bright + 0.1f).coerceAtMost(1.5f); refresh() }
        ), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        card.addView(row(
            button("CANCEL") { closeEditor(layer) },
            button("SAVE") {
                wall.updateItem(index, item)
                closeEditor(layer)
                close()
                show()
            }
        ), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        refresh()
        layer.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply {
            setMargins(dp(14), 0, dp(14), 0)
        })
        root.addView(layer, FrameLayout.LayoutParams(-1, -1))
        layer.animate().alpha(1f).setDuration(160).start()
    }

    private fun closeEditor(layer: FrameLayout) {
        layer.animate().alpha(0f).setDuration(140).withEndAction { root.removeView(layer) }.start()
    }

    private fun row(vararg buttons: TextView): LinearLayout = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        buttons.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), 0, dp(3), 0) }) }
    }

    private fun button(label: String, onTap: () -> Unit): TextView = TextView(act).apply {
        text = label
        textSize = 11f
        typeface = bold
        gravity = Gravity.CENTER
        setTextColor(design.card)
        background = GradientDrawable().apply {
            setColor(accent)
            cornerRadius = dp(design.radius).toFloat()
        }
        setPadding(dp(10), dp(9), dp(10), dp(9))
        setOnClickListener { onTap() }
    }
}
