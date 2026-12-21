package com.example.slingshot

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Persona-style folder menu: a dim screen, a slanted title tag and one slanted row per app
 * with its icon and name. Tap a row to open that app. Tap outside to close.
 */
class FolderMenu(
    private val act: Activity,
    private val root: FrameLayout,
    private val prefs: SharedPreferences
) {
    private val d = act.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()
    private val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val design: Design get() = Design.of(prefs)
    private var overlay: FrameLayout? = null

    fun isShowing(): Boolean = overlay != null

    fun show(folder: DockFolder) {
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
        menu.addView(
            TextView(act).apply {
                text = folder.name.uppercase()
                textSize = 13f
                letterSpacing = 0.18f
                typeface = bold
                setTextColor(Color.WHITE)
                background = SlantDrawable(Color.BLACK, design.accent ?: Color.RED, d)
                setPadding(dp(26), dp(8), dp(26), dp(12))
            },
            LinearLayout.LayoutParams(-2, -2).apply {
                gravity = Gravity.END
                bottomMargin = dp(10)
            }
        )

        if (folder.apps.isEmpty()) {
            menu.addView(
                TextView(act).apply {
                    text = "EMPTY · LONG-PRESS THE FOLDER TO ADD APPS"
                    textSize = 9f
                    typeface = bold
                    setTextColor(design.muted)
                    background = SlantDrawable(Color.BLACK, design.muted, d)
                    setPadding(dp(18), dp(8), dp(18), dp(10))
                },
                LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END }
            )
        }
        folder.apps.forEachIndexed { i, key ->
            val row = appRow(key, i) ?: return@forEachIndexed
            menu.addView(row, LinearLayout.LayoutParams(-2, -2).apply {
                gravity = Gravity.END
                topMargin = dp(8)
            })
        }

        layer.addView(menu, FrameLayout.LayoutParams(-1, -1))
        root.addView(layer, FrameLayout.LayoutParams(-1, -1))
        overlay = layer
        layer.animate().alpha(1f).setDuration(180).start()
    }

    private fun appRow(key: String, index: Int): View? {
        val cn = ComponentName.unflattenFromString(key) ?: return null
        if (HideStore.isHidden(act, cn.packageName)) return null
        val item = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBackground(act, design)
            setPadding(dp(18), dp(10), dp(26), dp(12))
            alpha = 0f
            translationX = dp(260).toFloat()
            setOnClickListener {
                close()
                launch(cn)
            }
        }
        item.addView(
            ImageView(act).apply {
                setImageDrawable(FolderStore.icon(act, key))
                scaleType = ImageView.ScaleType.FIT_CENTER
            },
            LinearLayout.LayoutParams(dp(36), dp(36))
        )
        item.addView(
            TextView(act).apply {
                text = FolderStore.label(act, key).uppercase()
                textSize = 13f
                letterSpacing = 0.06f
                typeface = bold
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(14) }
        )
        item.animate()
            .translationX(0f)
            .alpha(1f)
            .setStartDelay(80L * (index + 1))
            .setDuration(260)
            .setInterpolator(OvershootInterpolator(1.05f))
            .start()
        return item
    }

    private fun launch(cn: ComponentName) {
        act.startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun close() {
        val layer = overlay ?: return
        overlay = null
        layer.animate().alpha(0f).setDuration(160).withEndAction { root.removeView(layer) }.start()
    }
}
