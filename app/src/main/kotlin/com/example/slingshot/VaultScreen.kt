package com.example.slingshot

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Full-screen vault. Hidden apps as simple cards, each with a 24-hour bar showing when it's hidden.
 * Tap a card to open, reschedule or unhide it. "+ Hide an app" adds one. Password sits top right.
 */
object VaultScreen {

    fun show(act: Activity, onChanged: () -> Unit) {
        val content = act.findViewById<ViewGroup>(android.R.id.content)
        val prefs = act.getSharedPreferences("astral", Context.MODE_PRIVATE)
        val design = Design.of(prefs)
        val accent = design.accent ?: design.info
        val d = act.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * d).toInt()

        val column = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(28))
        }
        val scroll = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            addView(column)
        }
        val layer = FrameLayout(act).apply {
            setBackgroundColor(design.surface)
            isClickable = true
            addView(scroll, FrameLayout.LayoutParams(-1, -1))
        }

        fun close() {
            content.removeView(layer)
            onChanged()
        }

        fun rounded(color: Int, r: Int): GradientDrawable = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(r).toFloat()
        }

        fun text(s: String, size: Float, color: Int, bold: Boolean = false): TextView = TextView(act).apply {
            this.text = s
            textSize = size
            setTextColor(color)
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
        }

        fun lp(top: Int): LinearLayout.LayoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

        fun iconView(pkg: String): ImageView = ImageView(act).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            try {
                setImageDrawable(act.packageManager.getApplicationIcon(pkg))
            } catch (e: Exception) {
                // app gone: leave the icon blank
            }
        }

        fun dayBar(window: Int, on: Int, off: Int): View = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            for (h in 0 until 24) {
                val hidden = when (window) {
                    HideStore.NIGHT -> h >= 22 || h < 7
                    HideStore.DAY -> h in 9 until 18
                    else -> true
                }
                addView(
                    View(act).apply { setBackgroundColor(if (hidden) on else off) },
                    LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(1), 0, dp(1), 0) }
                )
            }
        }

        lateinit var rebuild: () -> Unit

        fun entryCard(e: HideStore.Entry): View = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(design.card, 16)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { Vault.entryMenu(act, e) { rebuild() } }

            val top = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            top.addView(iconView(e.pkg), LinearLayout.LayoutParams(dp(32), dp(32)).apply { rightMargin = dp(12) })
            val names = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            names.addView(text(Vault.appLabel(act, e.pkg), 15f, Color.WHITE, true))
            names.addView(text(HideStore.WINDOW_NAMES[e.window], 12f, design.muted))
            top.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
            addView(top)
            addView(dayBar(e.window, accent, design.card2), LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(12) })
        }

        fun addRow(): View = text("+  Hide an app", 15f, accent, true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setStroke(dp(1), design.muted)
                cornerRadius = dp(16).toFloat()
            }
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setOnClickListener { Vault.pickAppToHide(act) { rebuild() } }
        }

        rebuild = {
            column.removeAllViews()

            val head = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(text("✕", 22f, Color.WHITE).apply {
                setPadding(dp(4), dp(4), dp(16), dp(4))
                setOnClickListener { close() }
            })
            head.addView(text("Hidden apps", 18f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
            head.addView(text("Password", 14f, accent, true).apply {
                setOnClickListener { Vault.setPasswordDialog(act) { } }
            })
            column.addView(head)

            val entries = HideStore.entries(act)
            column.addView(
                text(
                    if (entries.isEmpty()) "Nothing hidden yet" else "${entries.size} hidden · tap to change",
                    15f, Color.rgb(230, 230, 230)
                ).apply {
                    background = rounded(design.card, 16)
                    setPadding(dp(18), dp(16), dp(18), dp(16))
                },
                lp(20)
            )

            column.addView(text("APPS", 11f, design.muted, true), lp(28))
            val iconRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                background = rounded(design.card, 16)
                setPadding(dp(14), dp(14), dp(14), dp(14))
            }
            entries.take(6).forEach { e ->
                iconRow.addView(iconView(e.pkg), LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(10) })
            }
            if (entries.isEmpty()) iconRow.addView(text("None", 13f, design.muted))
            column.addView(iconRow, lp(8))

            if (entries.isNotEmpty()) {
                column.addView(text("SCHEDULES", 11f, design.muted, true), lp(28))
                entries.forEach { column.addView(entryCard(it), lp(8)) }
            }

            column.addView(addRow(), lp(14))
        }

        rebuild()
        content.addView(layer, FrameLayout.LayoutParams(-1, -1))
        layer.alpha = 0f
        layer.animate().alpha(1f).setDuration(180).start()
    }
}
