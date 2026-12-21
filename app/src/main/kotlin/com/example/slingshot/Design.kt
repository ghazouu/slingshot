package com.example.slingshot

import android.app.Activity
import android.app.AlertDialog
import android.content.SharedPreferences
import android.graphics.Color

/**
 * A look for the launcher's panels. The accent colour still comes from Launcher settings,
 * so each design only changes surfaces, text tones and status colours.
 */
data class Design(
    val name: String,
    val shell: Int,      // big translucent panel behind the dashboard, tasks and quests
    val homeCard: Int,   // compact home card
    val panel: Int,      // panels, dock and app drawer
    val card: Int,       // cards inside panels
    val surface: Int,    // notification centre background
    val card2: Int,      // notification cards
    val muted: Int,      // secondary text
    val danger: Int,
    val info: Int,
    val gold: Int,
    val accent: Int? = null,   // overrides Launcher settings when set
    val radius: Int = 14,      // card corner radius in dp
    val slant: Boolean = false // Persona-style slanted cards
) {
    companion object {
        const val KEY = "design"

        /** A Phantom Thieves theme: slanted black panels in the member's colour. */
        private fun member(name: String, accent: Int) = Design(
            name,
            Color.argb(248, 8, 8, 8), Color.argb(238, 14, 14, 14),
            Color.rgb(18, 18, 18), Color.rgb(26, 26, 26), Color.rgb(10, 10, 10), Color.rgb(22, 22, 22),
            Color.rgb(200, 200, 200), Color.rgb(230, 0, 18), Color.rgb(255, 255, 255), Color.rgb(255, 214, 0),
            accent = accent, radius = 2, slant = true
        )

        val all: List<Design> = listOf(
            Design(
                "Terminal",
                Color.argb(242, 11, 16, 32), Color.argb(230, 16, 25, 32),
                Color.rgb(16, 25, 32), Color.rgb(11, 18, 24), Color.rgb(8, 15, 20), Color.rgb(14, 23, 29),
                Color.rgb(140, 153, 170), Color.rgb(235, 100, 110), Color.rgb(120, 170, 230), Color.rgb(240, 200, 100)
            ),
            Design(
                "Ember",
                Color.argb(242, 24, 15, 13), Color.argb(230, 30, 20, 18),
                Color.rgb(34, 24, 22), Color.rgb(24, 16, 15), Color.rgb(18, 12, 11), Color.rgb(31, 21, 19),
                Color.rgb(170, 150, 140), Color.rgb(240, 96, 80), Color.rgb(230, 160, 110), Color.rgb(255, 200, 110)
            ),
            Design(
                "Frost",
                Color.argb(242, 14, 20, 30), Color.argb(230, 18, 27, 40),
                Color.rgb(22, 32, 46), Color.rgb(16, 24, 36), Color.rgb(12, 18, 28), Color.rgb(20, 30, 44),
                Color.rgb(130, 150, 175), Color.rgb(240, 110, 120), Color.rgb(120, 200, 255), Color.rgb(250, 215, 120)
            ),
            Design(
                "Plum",
                Color.argb(242, 20, 11, 26), Color.argb(230, 28, 16, 36),
                Color.rgb(34, 20, 46), Color.rgb(24, 14, 33), Color.rgb(18, 10, 25), Color.rgb(31, 18, 42),
                Color.rgb(165, 145, 185), Color.rgb(245, 100, 130), Color.rgb(170, 150, 255), Color.rgb(245, 200, 120)
            ),
            Design(
                "Ink",
                Color.argb(245, 0, 0, 0), Color.argb(235, 12, 12, 12),
                Color.rgb(18, 18, 18), Color.rgb(10, 10, 10), Color.rgb(6, 6, 6), Color.rgb(16, 16, 16),
                Color.rgb(150, 150, 150), Color.rgb(240, 100, 100), Color.rgb(200, 200, 200), Color.rgb(230, 200, 120)
            ),
            Design(
                "Persona 5",
                Color.argb(248, 8, 8, 8), Color.argb(238, 14, 14, 14),
                Color.rgb(18, 18, 18), Color.rgb(26, 26, 26), Color.rgb(10, 10, 10), Color.rgb(22, 22, 22),
                Color.rgb(200, 200, 200), Color.rgb(230, 0, 18), Color.rgb(255, 255, 255), Color.rgb(255, 214, 0),
                accent = Color.rgb(230, 0, 18), radius = 2, slant = true
            ),
            member("Joker", Color.rgb(230, 0, 18)),
            member("Ryuji", Color.rgb(243, 152, 0)),
            member("Ann", Color.rgb(233, 85, 155)),
            member("Yusuke", Color.rgb(142, 68, 173)),
            member("Makoto", Color.rgb(0, 102, 204)),
            member("Futaba", Color.rgb(0, 166, 118)),
            member("Morgana", Color.rgb(240, 240, 240)),
            Design(
                "Synthwave",
                Color.argb(242, 18, 6, 30), Color.argb(230, 26, 10, 42),
                Color.rgb(30, 12, 48), Color.rgb(38, 16, 60), Color.rgb(22, 8, 36), Color.rgb(46, 20, 70),
                Color.rgb(180, 150, 220), Color.rgb(255, 70, 140), Color.rgb(90, 220, 255), Color.rgb(255, 200, 80),
                accent = Color.rgb(255, 60, 180), radius = 16, slant = false
            ),
            Design(
                "JoJo",
                Color.argb(245, 20, 10, 40), Color.argb(235, 30, 14, 56),
                Color.rgb(35, 18, 60), Color.rgb(45, 24, 78), Color.rgb(26, 12, 46), Color.rgb(52, 28, 88),
                Color.rgb(200, 185, 230), Color.rgb(255, 60, 120), Color.rgb(60, 220, 255), Color.rgb(255, 200, 40),
                accent = Color.rgb(255, 190, 0), radius = 4, slant = true
            ),
            Design(
                "Cyberpunk",
                Color.argb(245, 10, 10, 14), Color.argb(235, 16, 16, 22),
                Color.rgb(22, 22, 30), Color.rgb(30, 30, 40), Color.rgb(14, 14, 20), Color.rgb(36, 36, 48),
                Color.rgb(150, 150, 165), Color.rgb(255, 40, 90), Color.rgb(0, 230, 255), Color.rgb(252, 238, 10),
                accent = Color.rgb(252, 238, 10), radius = 2, slant = true
            ),
            Design(
                "Evangelion",
                Color.argb(245, 18, 8, 30), Color.argb(235, 26, 12, 42),
                Color.rgb(34, 14, 50), Color.rgb(44, 20, 64), Color.rgb(24, 10, 38), Color.rgb(52, 24, 76),
                Color.rgb(190, 170, 210), Color.rgb(255, 90, 40), Color.rgb(124, 252, 0), Color.rgb(255, 200, 60),
                accent = Color.rgb(124, 252, 0), radius = 2, slant = false
            ),
            Design(
                "Vaporwave",
                Color.argb(242, 40, 10, 60), Color.argb(230, 52, 16, 76),
                Color.rgb(60, 20, 90), Color.rgb(72, 26, 104), Color.rgb(46, 14, 72), Color.rgb(84, 32, 118),
                Color.rgb(210, 180, 235), Color.rgb(255, 80, 160), Color.rgb(80, 240, 230), Color.rgb(255, 220, 120),
                accent = Color.rgb(255, 110, 199), radius = 20, slant = false
            ),
            Design(
                "Material You",
                Color.argb(245, 22, 18, 30), Color.argb(235, 26, 22, 36),
                Color.rgb(22, 18, 30), Color.rgb(30, 26, 40), Color.rgb(16, 13, 22), Color.rgb(38, 33, 50),
                Color.rgb(180, 175, 195), Color.rgb(230, 80, 80), Color.rgb(200, 190, 255), Color.rgb(255, 200, 80),
                accent = Color.rgb(103, 80, 164), radius = 20, slant = false
            )
        )

        const val MATERIAL = "Material You"

        /** The theme to show: the active wallpaper's theme (or Material You), else the global pick. */
        fun of(p: SharedPreferences): Design {
            val name = p.getString("effective_theme", null)
                ?: all[p.getInt(KEY, 0).coerceIn(0, all.size - 1)].name
            if (name == MATERIAL) return materialFrom(p.getInt("material_seed", 0xFF6750A4.toInt()))
            return all.firstOrNull { it.name == name } ?: all[0]
        }

        private fun withAlpha(col: Int, a: Int): Int = Color.argb(a, Color.red(col), Color.green(col), Color.blue(col))

        /** Builds a Material-style palette from one seed colour (usually the wallpaper's dominant colour). */
        fun materialFrom(seed: Int): Design {
            val hsv = FloatArray(3)
            Color.colorToHSV(seed, hsv)
            val h = hsv[0]
            fun c(s: Float, v: Float): Int = Color.HSVToColor(floatArrayOf(h, s, v))
            val accent = Color.HSVToColor(floatArrayOf(h, hsv[1].coerceIn(0.5f, 0.9f), 0.95f))
            return Design(
                MATERIAL,
                withAlpha(c(0.25f, 0.10f), 245), withAlpha(c(0.25f, 0.12f), 235),
                c(0.25f, 0.10f), c(0.22f, 0.16f), c(0.30f, 0.07f), c(0.22f, 0.20f),
                c(0.12f, 0.72f), Color.HSVToColor(floatArrayOf(4f, 0.7f, 0.95f)),
                c(0.35f, 0.98f), Color.HSVToColor(floatArrayOf(45f, 0.6f, 1f)),
                accent = accent, radius = 20, slant = false
            )
        }
    }
}

/** Lists the designs; picking one saves it and calls [onPick] (the launcher recreates itself). */
fun showDesignPicker(act: Activity, prefs: SharedPreferences, onPick: () -> Unit) {
    val names = Design.all.map { it.name }.toTypedArray()
    AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle("Design")
        .setItems(names) { _, which ->
            prefs.edit().putInt(Design.KEY, which).apply()
            FakeWallpaper.applyThemeToActive(prefs, Design.all[which].name)
            onPick()
        }
        .setNegativeButton("Cancel", null)
        .show()
}
