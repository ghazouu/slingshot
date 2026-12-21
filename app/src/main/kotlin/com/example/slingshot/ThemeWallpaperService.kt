package com.example.slingshot

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder

/**
 * Live wallpaper that follows the launcher theme.
 * Slanted themes get sweeping accent bars, rounded themes get pulsing rings.
 * It reads the same saved design as the launcher, so switching themes updates it.
 */
class ThemeWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = ThemeEngine()

    inner class ThemeEngine : Engine() {

        private val handler = Handler(Looper.getMainLooper())
        private val frame = object : Runnable {
            override fun run() {
                draw()
                handler.postDelayed(this, 33L)
            }
        }
        private val prefs = getSharedPreferences("astral", MODE_PRIVATE)
        private val density = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private var t = 0f

        override fun onVisibilityChanged(visible: Boolean) {
            handler.removeCallbacks(frame)
            if (visible) handler.post(frame)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder?) {
            super.onSurfaceDestroyed(holder)
            handler.removeCallbacks(frame)
        }

        private fun draw() {
            val holder = surfaceHolder ?: return
            val c = holder.lockCanvas() ?: return
            try {
                scene(c)
            } finally {
                holder.unlockCanvasAndPost(c)
            }
            t += 0.02f
        }

        private fun scene(c: Canvas) {
            val design = Design.of(prefs)
            val accent = design.accent ?: design.info
            val w = c.width.toFloat()
            val h = c.height.toFloat()
            c.drawColor(design.surface)

            if (design.slant) {
                val bandW = w * 0.12f
                val skew = h * 0.18f
                paint.style = Paint.Style.FILL
                for (i in 0..6) {
                    val x = ((i * w / 4f) + t * 120f) % (w + skew * 2) - skew * 2
                    path.reset()
                    path.moveTo(x, 0f)
                    path.lineTo(x + bandW, 0f)
                    path.lineTo(x + bandW - skew, h)
                    path.lineTo(x - skew, h)
                    path.close()
                    paint.color = withAlpha(accent, if (i % 2 == 0) 60 else 28)
                    c.drawPath(path, paint)
                }
            } else {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f * density
                for (i in 0 until 6) {
                    val phase = (t * 0.6f + i / 6f) % 1f
                    val r = phase * Math.max(w, h) * 0.8f
                    paint.color = withAlpha(accent, ((1f - phase) * 90f).toInt())
                    c.drawCircle(w / 2f, h * 0.45f, r, paint)
                }
            }
        }

        private fun withAlpha(color: Int, alpha: Int): Int =
            Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }
}
