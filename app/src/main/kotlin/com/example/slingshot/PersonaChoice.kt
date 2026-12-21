package com.example.slingshot

import android.app.Activity
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Persona-style command menu: the screen dims and slanted black options slide in one by one.
 * Used for swipe up. Tap an option to open it, or tap outside to close.
 */
class PersonaChoice(
    private val act: Activity,
    private val root: FrameLayout,
    private val prefs: SharedPreferences
) {

    private val d = act.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()
    private var overlay: FrameLayout? = null

    fun isShowing(): Boolean = overlay != null

    fun show(options: List<Pair<String, () -> Unit>>) {
        if (overlay != null) return

        val layer = FrameLayout(act).apply {
            setBackgroundColor(Color.argb(170, 0, 0, 0))
            alpha = 0f
            elevation = dp(40).toFloat()
            setOnClickListener { close() }
        }

        val menu = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(0, 0, dp(18), 0)
        }

        val head = TextView(act).apply {
            text = "WHAT NOW?"
            textSize = 13f
            letterSpacing = 0.18f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = cardBackground(act, Design.of(prefs))
            setPadding(dp(26), dp(8), dp(26), dp(12))
            alpha = 0f
            translationX = dp(260).toFloat()
        }
        menu.addView(head, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END })
        head.animate().translationX(0f).alpha(1f).setDuration(220).start()

        options.forEachIndexed { i, (label, action) ->
            val item = TextView(act).apply {
                text = label.uppercase()
                textSize = 26f
                letterSpacing = 0.06f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = cardBackground(act, Design.of(prefs))
                setPadding(dp(34), dp(16), dp(34), dp(20))
                alpha = 0f
                translationX = dp(260).toFloat()
                setOnClickListener { pick(action) }
            }
            menu.addView(item, LinearLayout.LayoutParams(-2, -2).apply {
                gravity = Gravity.END
                topMargin = dp(10)
            })
            item.animate()
                .translationX(0f)
                .alpha(1f)
                .setStartDelay(90L * (i + 1))
                .setDuration(260)
                .setInterpolator(OvershootInterpolator(1.05f))
                .start()
        }

        layer.addView(menu, FrameLayout.LayoutParams(-1, -1))
        root.addView(layer, FrameLayout.LayoutParams(-1, -1))
        overlay = layer
        layer.animate().alpha(1f).setDuration(180).start()
    }

    private fun pick(action: () -> Unit) {
        close()
        action()
    }

    fun close() {
        val layer = overlay ?: return
        overlay = null
        layer.animate()
            .alpha(0f)
            .setDuration(160)
            .withEndAction { root.removeView(layer) }
            .start()
    }
}
