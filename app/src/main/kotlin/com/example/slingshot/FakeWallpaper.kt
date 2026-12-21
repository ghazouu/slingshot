package com.example.slingshot

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Paint
import android.graphics.Region
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * One wallpaper in the library. mode: 0 fill, 1 fit, 2 stretch.
 * zoom 1..3, pan -1..1 on each axis. Crop settings are saved per wallpaper.
 */
class WallItem(
    val uri: String,
    val video: Boolean,
    var mode: Int = 0,
    var zoom: Float = 1f,
    var panX: Float = 0f,
    var panY: Float = 0f,
    var bright: Float = 1f,
    var theme: String? = null
) {
    fun copy(): WallItem = WallItem(uri, video, mode, zoom, panX, panY, bright, theme)
}

/**
 * In-launcher wallpaper. Nothing is set as the system wallpaper.
 * Library and crop settings live in preferences. Videos loop silently and pause in the background.
 */
class FakeWallpaper(
    private val act: Activity,
    private val prefs: SharedPreferences,
    private val root: FrameLayout
) {
    companion object {
        const val KEY_LIB = "wall_lib"
        const val KEY_ACTIVE = "wall_active"
        const val KEY_FX = "wall_fx"
        const val FADE_MS = 650L
        const val BURN_MS = 1400L
        const val KEY_EFFECTIVE = "effective_theme"

        fun readLibrary(p: SharedPreferences): MutableList<WallItem> {
            val out = mutableListOf<WallItem>()
            try {
                val a = JSONArray(p.getString(KEY_LIB, "[]"))
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    out.add(
                        WallItem(
                            o.getString("uri"),
                            o.optBoolean("video", false),
                            o.optInt("mode", 0),
                            o.optDouble("zoom", 1.0).toFloat(),
                            o.optDouble("panX", 0.0).toFloat(),
                            o.optDouble("panY", 0.0).toFloat(),
                            o.optDouble("bright", 1.0).toFloat(),
                            o.optString("theme", "").ifEmpty { null }
                        )
                    )
                }
            } catch (e: Exception) {
                // corrupt library: start empty
            }
            return out
        }

        fun writeLibrary(p: SharedPreferences, list: List<WallItem>) {
            val a = JSONArray()
            list.forEach {
                a.put(
                    JSONObject()
                        .put("uri", it.uri)
                        .put("video", it.video)
                        .put("mode", it.mode)
                        .put("zoom", it.zoom.toDouble())
                        .put("panX", it.panX.toDouble())
                        .put("panY", it.panY.toDouble())
                        .put("bright", it.bright.toDouble())
                        .put("theme", it.theme ?: "")
                )
            }
            p.edit().putString(KEY_LIB, a.toString()).apply()
        }

        /** The theme to show: the active wallpaper's own theme, otherwise Material You. */
        fun recomputeTheme(p: SharedPreferences) {
            val lib = readLibrary(p)
            val item = lib.getOrNull(p.getInt(KEY_ACTIVE, 0))
            val name = when {
                lib.isEmpty() -> Design.all[p.getInt(Design.KEY, 0).coerceIn(0, Design.all.size - 1)].name
                item?.theme != null -> item.theme
                else -> Design.MATERIAL
            }
            p.edit().putString(KEY_EFFECTIVE, name).apply()
        }

        /** Sets the active wallpaper's theme (null = default) and updates the effective theme. */
        fun applyThemeToActive(p: SharedPreferences, name: String?) {
            val lib = readLibrary(p)
            val idx = p.getInt(KEY_ACTIVE, 0)
            if (idx in lib.indices) {
                lib[idx].theme = name
                writeLibrary(p, lib)
            }
            recomputeTheme(p)
        }

        /** Darkens below 1.0 (black overlay), brightens above 1.0 (white overlay). */
        fun shadeFor(bright: Float): Int =
            if (bright < 1f) Color.argb(((1f - bright) * 220f).toInt().coerceIn(0, 255), 0, 0, 0)
            else Color.argb(((bright - 1f) * 160f).toInt().coerceIn(0, 255), 255, 255, 255)
        val STYLE_NAMES = listOf("Slide", "Zoom", "Flip", "Iris", "Overlap", "Burn")
    }

    private val dm = act.resources.displayMetrics
    private var current: FrameLayout? = null
    private val players = mutableMapOf<FrameLayout, MediaPlayer>()
    private var playing = true

    // State of a burn that is still running, so it can be finished early
    private var burnAnim: ValueAnimator? = null
    private var burnWrap: BurnWrapper? = null
    private var burnLayer: FrameLayout? = null
    private var burnOld: FrameLayout? = null
    private var burnPos = 0

    // Auto-change: rotates through the library every few minutes
    private val autoHandler = Handler(Looper.getMainLooper())
    private val autoTick = Runnable {
        if (autoOn()) {
            step(1)
            scheduleAuto()
        }
    }

    init {
        // Let the system wallpaper (or live wallpaper) show through the launcher window
        act.window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        act.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
    }

    fun library(): MutableList<WallItem> = readLibrary(prefs)

    private fun saveLibrary(list: List<WallItem>) = writeLibrary(prefs, list)

    fun activeIndex(): Int = prefs.getInt(KEY_ACTIVE, 0)

    fun add(uri: Uri, video: Boolean) {
        val list = library()
        list.add(WallItem(uri.toString(), video))
        saveLibrary(list)
        setActive(list.size - 1, 1)
    }

    fun setActive(index: Int, direction: Int) {
        val n = library().size
        if (n == 0) return
        prefs.edit().putInt(KEY_ACTIVE, index.coerceIn(0, n - 1)).apply()
        showActive(animated = true, direction = direction)
        scheduleAuto()
    }

    fun updateItem(index: Int, item: WallItem) {
        val list = library()
        if (index !in list.indices) return
        list[index] = item
        saveLibrary(list)
        if (index == activeIndex()) {
            val before = prefs.getString(KEY_EFFECTIVE, null)
            showActive(animated = false)
            if (before != null && before != prefs.getString(KEY_EFFECTIVE, null)) {
                root.postDelayed({ act.recreate() }, 300)
            }
        }
    }

    /** Copies a photo or video from the Photos app into the launcher's own storage, then adds it. */
    fun importFrom(src: Uri, video: Boolean) {
        Thread {
            try {
                val dir = java.io.File(act.filesDir, "wallpapers").apply { mkdirs() }
                val dst = java.io.File(dir, "wall_${System.currentTimeMillis()}.${if (video) "mp4" else "jpg"}")
                val input = act.contentResolver.openInputStream(src)
                if (input == null) {
                    act.runOnUiThread { android.widget.Toast.makeText(act, "Couldn't open that file", android.widget.Toast.LENGTH_SHORT).show() }
                    return@Thread
                }
                input.use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
                act.runOnUiThread { add(Uri.fromFile(dst), video) }
            } catch (e: Exception) {
                act.runOnUiThread { android.widget.Toast.makeText(act, "Couldn't load that file", android.widget.Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    fun next() = step(1)

    fun prev() = step(-1)

    private fun step(dir: Int) {
        val n = library().size
        if (n == 0) return
        setActive(((activeIndex() + dir) % n + n) % n, dir)
    }

    fun removeCurrent() {
        val list = library()
        val idx = activeIndex()
        if (idx !in list.indices) return
        list.removeAt(idx)
        saveLibrary(list)
        prefs.edit().putInt(KEY_ACTIVE, idx.coerceAtMost(Math.max(0, list.size - 1))).apply()
        showActive(animated = true, direction = -1)
    }

    fun style(): Int = prefs.getInt(KEY_FX, 0)

    fun cycleStyle(): String {
        val next = (style() + 1) % STYLE_NAMES.size
        prefs.edit().putInt(KEY_FX, next).apply()
        return STYLE_NAMES[next]
    }

    /** Shows the active wallpaper with the chosen transition style. */
    fun showActive(animated: Boolean, direction: Int = 1) {
        finishBurn()
        refreshMaterialSeed(library().getOrNull(activeIndex()))
        val before = prefs.getString(KEY_EFFECTIVE, null)
        recomputeTheme(prefs)
        if (animated && before != null && before != prefs.getString(KEY_EFFECTIVE, null)) {
            root.postDelayed({ act.recreate() }, FADE_MS)
        }
        val item = library().getOrNull(activeIndex())
        val layer = buildLayer(item)
        val old = current
        val pos = if (old == null) -1 else root.indexOfChild(old)
        val fx = style()

        if (old == null || !animated) {
            root.addView(layer, pos + 1, FrameLayout.LayoutParams(-1, -1))
            current = layer
            if (old != null) removeOld(old)
            return
        }
        if (fx == 5) {
            burn(old, layer, pos)
            return
        }
        root.addView(layer, pos + 1, FrameLayout.LayoutParams(-1, -1))
        current = layer

        val anim = layer.animate().setDuration(FADE_MS).withEndAction { removeOld(old) }
        when (fx) {
            0 -> {
                layer.alpha = 0f
                layer.translationX = dm.widthPixels * 0.18f * direction
                anim.alpha(1f).translationX(0f)
            }
            1 -> {
                layer.alpha = 0f
                layer.scaleX = 1.25f
                layer.scaleY = 1.25f
                anim.alpha(1f).scaleX(1f).scaleY(1f)
            }
            2 -> {
                layer.cameraDistance = dm.density * 12000f
                layer.alpha = 0f
                layer.rotationY = 80f * -direction
                anim.alpha(1f).rotationY(0f)
            }
            3 -> {
                layer.alpha = 0f
                layer.scaleX = 0f
                layer.scaleY = 0f
                anim.alpha(1f).scaleX(1f).scaleY(1f)
            }
            else -> {
                // Overlap: the new one slides over, the old one shrinks and dims underneath
                layer.translationX = dm.widthPixels * direction.toFloat()
                anim.translationX(0f)
                old.animate().scaleX(0.9f).scaleY(0.9f).alpha(0.45f).setDuration(FADE_MS).start()
            }
        }
        anim.start()
    }

    /** Burn: the old wallpaper burns away from a spot, revealing the new one behind it. */
    private fun burn(old: FrameLayout, layer: FrameLayout, pos: Int) {
        val wrap = BurnWrapper(act)
        root.removeView(old)
        wrap.addView(layer, FrameLayout.LayoutParams(-1, -1))
        wrap.addView(old, FrameLayout.LayoutParams(-1, -1))
        root.addView(wrap, pos, FrameLayout.LayoutParams(-1, -1))
        current = layer
        burnWrap = wrap
        burnLayer = layer
        burnOld = old
        burnPos = pos
        burnAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = BURN_MS
            addUpdateListener { wrap.progress = it.animatedValue as Float }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    finishBurn()
                }
            })
            start()
        }
    }

    /**
     * Ends a burn right away, whether it finished or was interrupted by another swap.
     * Puts the new wallpaper back in the normal stack so it's always on screen.
     */
    private fun finishBurn() {
        val wrap = burnWrap ?: return
        burnAnim?.cancel()
        burnAnim = null
        val layer = burnLayer
        val old = burnOld
        wrap.removeAllViews()
        root.removeView(wrap)
        if (layer != null) {
            if (layer.parent == null) root.addView(layer, burnPos, FrameLayout.LayoutParams(-1, -1))
            current = layer
        }
        if (old != null) removeOld(old)
        burnWrap = null
        burnLayer = null
        burnOld = null
    }

    private fun removeOld(old: FrameLayout) {
        players.remove(old)?.release()
        root.removeView(old)
    }

    private fun buildLayer(item: WallItem?): FrameLayout {
        val layer = FrameLayout(act)
        // No picture chosen: stay transparent so the system or live wallpaper shows through
        if (item == null) return layer
        layer.setBackgroundColor(Design.of(prefs).surface)

        if (item.video) {
            val tv = TextureView(act)
            layer.addView(tv, FrameLayout.LayoutParams(-1, -1))
            tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                // Every time the texture is (re)created, start a fresh player on it.
                // Reusing a player after its surface went away fails silently and leaves black.
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                    players.remove(layer)?.release()
                    val mp = MediaPlayer()
                    players[layer] = mp
                    try {
                        mp.setDataSource(act, Uri.parse(item.uri))
                        mp.setSurface(Surface(st))
                        mp.isLooping = true
                        mp.setVolume(0f, 0f)
                        mp.setOnVideoSizeChangedListener { _, vw, vh -> placeVideo(tv, item, vw, vh) }
                        mp.setOnPreparedListener { if (playing) it.start() }
                        mp.prepareAsync()
                    } catch (e: Exception) {
                        // unreadable video: the surface colour shows instead
                    }
                }

                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}

                // Release the player before its surface disappears
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    players.remove(layer)?.release()
                    return true
                }

                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
        } else {
            val bmp = decodeImage(Uri.parse(item.uri))
            layer.addView(CropView(act, bmp, item), FrameLayout.LayoutParams(-1, -1))
        }
        layer.addView(
            View(act).apply { setBackgroundColor(shadeFor(item.bright)) },
            FrameLayout.LayoutParams(-1, -1)
        )
        return layer
    }

    /** Applies the crop settings to a playing video through the texture transform. */
    private fun placeVideo(tv: TextureView, item: WallItem, vw: Int, vh: Int) {
        val viewW = tv.width.toFloat()
        val viewH = tv.height.toFloat()
        if (vw == 0 || vh == 0 || viewW == 0f || viewH == 0f) return
        val f = fitFor(item.mode, item.zoom, item.panX, item.panY, viewW, viewH, vw.toFloat(), vh.toFloat())
        val m = Matrix()
        m.setScale(f.w / viewW, f.h / viewH, viewW / 2f, viewH / 2f)
        m.postTranslate(f.tx - (viewW - f.w) / 2f, f.ty - (viewH - f.h) / 2f)
        tv.setTransform(m)
    }

    /** A small picture for the library grid. Videos use their first frame. */
    fun thumbnail(item: WallItem): Bitmap? = fullPicture(item)

    /** The picture at screen resolution, for previews and the crop editor. */
    fun fullPicture(item: WallItem): Bitmap? = try {
        if (item.video) {
            val r = MediaMetadataRetriever()
            r.setDataSource(act, Uri.parse(item.uri))
            val frame = r.getFrameAtTime(0)
            r.release()
            frame
        } else {
            decodeImage(Uri.parse(item.uri))
        }
    } catch (e: Exception) {
        null
    }

    private fun decodeImage(uri: Uri): Bitmap? = try {
        val w = dm.widthPixels
        val h = dm.heightPixels
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        act.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= w && bounds.outHeight / (sample * 2) >= h) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        act.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (e: Exception) {
        null
    }

    /** Picks the wallpaper's dominant colour for Material You. Recreates the launcher if it changed and Material You is active. */
    private fun refreshMaterialSeed(item: WallItem?) {
        if (item == null) return
        Thread {
            val seed = seedFrom(fullPicture(item))
            act.runOnUiThread {
                if (seed != null && seed != prefs.getInt("material_seed", 0)) {
                    prefs.edit().putInt("material_seed", seed).apply()
                    if (Design.of(prefs).name == Design.MATERIAL) {
                        root.postDelayed({ act.recreate() }, FADE_MS)
                    }
                }
            }
        }.start()
    }

    /** Average of the vivid pixels (or of all pixels if there aren't any). */
    private fun seedFrom(bmp: Bitmap?): Int? {
        if (bmp == null) return null
        val step = Math.max(1, Math.min(bmp.width, bmp.height) / 40)
        var vr = 0L; var vg = 0L; var vb = 0L; var vn = 0
        var ar = 0L; var ag = 0L; var ab = 0L; var an = 0
        val hsv = FloatArray(3)
        var x = 0
        while (x < bmp.width) {
            var y = 0
            while (y < bmp.height) {
                val p = bmp.getPixel(x, y)
                val r = Color.red(p); val g = Color.green(p); val b = Color.blue(p)
                ar += r; ag += g; ab += b; an++
                Color.colorToHSV(p, hsv)
                if (hsv[1] > 0.25f && hsv[2] > 0.2f) {
                    vr += r; vg += g; vb += b; vn++
                }
                y += step
            }
            x += step
        }
        return when {
            vn > 0 -> Color.rgb((vr / vn).toInt(), (vg / vn).toInt(), (vb / vn).toInt())
            an > 0 -> Color.rgb((ar / an).toInt(), (ag / an).toInt(), (ab / an).toInt())
            else -> null
        }
    }

    fun autoOn(): Boolean = prefs.getBoolean("wall_auto", false)

    fun autoMinutes(): Int = prefs.getInt("wall_auto_min", 15)

    fun toggleAuto() {
        prefs.edit().putBoolean("wall_auto", !autoOn()).apply()
        scheduleAuto()
    }

    fun scheduleAuto() {
        autoHandler.removeCallbacks(autoTick)
        if (autoOn() && playing && library().size > 1) {
            autoHandler.postDelayed(autoTick, autoMinutes() * 60_000L)
        }
    }

    fun chooseInterval() {
        val options = intArrayOf(1, 5, 10, 15, 30, 60)
        val labels = options.map { "$it min" }.toTypedArray()
        android.app.AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Change wallpaper every")
            .setItems(labels) { _, which ->
                prefs.edit().putInt("wall_auto_min", options[which]).apply()
                scheduleAuto()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Theme chooser for one wallpaper. onPick gets null for the default (Material You). */
    fun themeDialog(current: String?, onPick: (String?) -> Unit) {
        val themes = Design.all.map { it.name }.filter { it != Design.MATERIAL }
        val labels = (listOf("Default (Material You)") + themes).toTypedArray()
        val checkedIndex = if (current == null) 0 else themes.indexOf(current) + 1
        android.app.AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Theme for this wallpaper")
            .setSingleChoiceItems(labels, checkedIndex) { dlg, which ->
                onPick(if (which == 0) null else themes[which - 1])
                dlg.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Theme chooser for the wallpaper on screen. */
    fun pickThemeForActive() {
        val before = prefs.getString(KEY_EFFECTIVE, null)
        themeDialog(library().getOrNull(activeIndex())?.theme) { chosen ->
            applyThemeToActive(prefs, chosen)
            if (before != null && before != prefs.getString(KEY_EFFECTIVE, null)) {
                root.postDelayed({ act.recreate() }, 200)
            }
        }
    }

    fun pause() {
        autoHandler.removeCallbacks(autoTick)
        playing = false
        players.values.forEach { if (it.isPlaying) it.pause() }
    }

    fun resume() {
        playing = true
        scheduleAuto()
        players.values.forEach {
            try {
                if (!it.isPlaying) it.start()
            } catch (e: Exception) {
                // not prepared yet; onPrepared starts it
            }
        }
    }
}

/**
 * Two layers: child 0 is the new wallpaper, child 1 the old one. The old one is drawn
 * everywhere except inside a growing, jagged burn shape, with an orange edge where the fire is.
 */
class BurnWrapper(ctx: Context) : FrameLayout(ctx) {

    var progress: Float = 0f
        set(v) {
            field = v
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val seed = (Math.random() * 6.28).toFloat()
    private val originX = 0.25f + (Math.random() * 0.5).toFloat()
    private val originY = 0.25f + (Math.random() * 0.5).toFloat()
    private val burnPath = Path()
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 3f
        color = android.graphics.Color.rgb(255, 130, 30)
    }
    private val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density * 1.2f
        color = android.graphics.Color.rgb(255, 240, 160)
    }

    private fun buildBurn(): Boolean {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w == 0f || h == 0f) return false
        val maxR = Math.hypot(w.toDouble(), h.toDouble()).toFloat()
        val r = progress * maxR * 1.05f
        val cx = w * originX
        val cy = h * originY
        burnPath.reset()
        var t = 0f
        var first = true
        while (t <= 6.2832f) {
            val wobble = 1f +
                0.10f * Math.sin((3 * t + seed).toDouble()).toFloat() +
                0.05f * Math.sin((7 * t + seed * 2).toDouble()).toFloat()
            val k = r * wobble
            val x = cx + Math.cos(t.toDouble()).toFloat() * k
            val y = cy + Math.sin(t.toDouble()).toFloat() * k
            if (first) {
                burnPath.moveTo(x, y)
                first = false
            } else {
                burnPath.lineTo(x, y)
            }
            t += 0.08f
        }
        burnPath.close()
        return true
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (childCount < 2) {
            super.dispatchDraw(canvas)
            return
        }
        val newer = getChildAt(0)
        val older = getChildAt(1)
        drawChild(canvas, newer, 0L)
        if (progress <= 0f) {
            drawChild(canvas, older, 0L)
            return
        }
        if (progress >= 1f || !buildBurn()) return

        canvas.save()
        canvas.clipPath(burnPath, Region.Op.DIFFERENCE)
        drawChild(canvas, older, 0L)
        canvas.restore()
        canvas.drawPath(burnPath, edge)
        canvas.drawPath(burnPath, core)
    }
}
