package com.example.slingshot

import android.app.Activity
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

/** Background pattern drawn behind the launcher. */
enum class WallPattern { GRID, STRIPES, DOTS, RAYS, SLASH }

private class WallSpec(val top: Int, val bottom: Int, val mark: Int, val pattern: WallPattern)

/** Wallpaper for each design, keyed by the design name. Edit here to restyle a theme's background. */
private fun wallSpec(name: String): WallSpec = when (name) {
    "Ember" -> WallSpec(Color.rgb(40, 20, 16), Color.rgb(12, 6, 6), Color.argb(60, 255, 140, 80), WallPattern.DOTS)
    "Frost" -> WallSpec(Color.rgb(30, 44, 62), Color.rgb(10, 16, 26), Color.argb(50, 170, 210, 255), WallPattern.RAYS)
    "Plum" -> WallSpec(Color.rgb(46, 22, 60), Color.rgb(12, 6, 18), Color.argb(50, 200, 140, 255), WallPattern.STRIPES)
    "Ink" -> WallSpec(Color.rgb(24, 24, 24), Color.rgb(0, 0, 0), Color.argb(28, 255, 255, 255), WallPattern.GRID)
    "Persona 5" -> WallSpec(Color.rgb(22, 22, 22), Color.rgb(0, 0, 0), Color.argb(255, 230, 0, 18), WallPattern.SLASH)
    else -> WallSpec(Color.rgb(10, 16, 28), Color.rgb(4, 8, 14), Color.argb(44, 120, 170, 230), WallPattern.GRID)
}

/** Builds the launcher wallpaper for the active design. Redrawn when the design changes (the launcher recreates itself). */
fun buildWallpaper(act: Activity, design: Design): Drawable {
    val s = wallSpec(design.name)
    val dm = act.resources.displayMetrics
    val w = dm.widthPixels.toFloat()
    val h = dm.heightPixels.toFloat()
    val density = dm.density

    val bmp = Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val bg = Paint().apply {
        shader = LinearGradient(0f, 0f, 0f, h, s.top, s.bottom, Shader.TileMode.CLAMP)
    }
    c.drawRect(0f, 0f, w, h, bg)

    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = s.mark
        style = Paint.Style.STROKE
        strokeWidth = density * 1.2f
    }
    val step = density * 28f

    when (s.pattern) {
        WallPattern.GRID -> {
            var x = 0f
            while (x < w) { c.drawLine(x, 0f, x, h, p); x += step }
            var y = 0f
            while (y < h) { c.drawLine(0f, y, w, y, p); y += step }
        }
        WallPattern.STRIPES -> {
            var x = -h
            while (x < w) { c.drawLine(x, 0f, x + h, h, p); x += step * 1.5f }
        }
        WallPattern.DOTS -> {
            p.style = Paint.Style.FILL
            var y = 0f
            var row = 0
            while (y < h) {
                var x = if (row % 2 == 0) 0f else step / 2f
                while (x < w) { c.drawCircle(x, y, density * 1.6f, p); x += step }
                y += step
                row++
            }
        }
        WallPattern.RAYS -> {
            val cx = w * 0.85f
            val cy = -h * 0.08f
            val len = h * 1.6f
            for (i in 0..24) {
                val a = 0.3 + i * (0.9 / 24.0)
                c.drawLine(cx, cy, cx + (Math.cos(a) * len).toFloat(), cy + (Math.sin(a) * len).toFloat(), p)
            }
        }
        WallPattern.SLASH -> {
            p.strokeWidth = density * 10f
            var x = -h
            var i = 0
            while (x < w) {
                if (i % 3 == 0) c.drawLine(x, 0f, x + h * 0.55f, h, p)
                x += step * 3.2f
                i++
            }
        }
    }
    return BitmapDrawable(act.resources, bmp)
}

private const val WALL_PREFIX = "theme_wall_"

/** Saves (or clears, when uri is null) the picture chosen for this theme. */
fun setThemeWallpaper(p: SharedPreferences, design: Design, uri: String?) {
    val e = p.edit()
    if (uri == null) e.remove(WALL_PREFIX + design.name) else e.putString(WALL_PREFIX + design.name, uri)
    e.apply()
}

/** The picture chosen for this theme, or the built-in pattern when none is set or it can't be read. */
fun wallpaperFor(act: Activity, p: SharedPreferences, design: Design): Drawable {
    val uri = p.getString(WALL_PREFIX + design.name, null)
    if (uri != null) {
        val bmp = loadUserWallpaper(act, Uri.parse(uri))
        if (bmp != null) return BitmapDrawable(act.resources, bmp)
    }
    return buildWallpaper(act, design)
}

/** Decodes the picture, scales it to fill the screen (centre crop) and dims it slightly for readability. */
private fun loadUserWallpaper(act: Activity, uri: Uri): Bitmap? = try {
    val dm = act.resources.displayMetrics
    val w = dm.widthPixels
    val h = dm.heightPixels
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    act.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val src = act.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        ?: return null
    val scale = maxOf(w / src.width.toFloat(), h / src.height.toFloat())
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val m = Matrix().apply {
        setScale(scale, scale)
        postTranslate(-(src.width * scale - w) / 2f, -(src.height * scale - h) / 2f)
    }
    c.drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG))
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = Color.argb(70, 0, 0, 0) })
    src.recycle()
    out
} catch (e: Exception) {
    null
}
