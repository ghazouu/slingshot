package com.example.slingshot

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import android.app.AlertDialog
import android.content.DialogInterface
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

data class Quote(val text: String, val by: String)

/** Quotes saved in preferences. Every time the home screen opens, a different one is picked. */
object QuoteStore {
    private const val KEY = "quotes"
    private const val KEY_LAST = "quote_last"

    fun all(p: SharedPreferences): MutableList<Quote> {
        val out = mutableListOf<Quote>()
        try {
            val a = JSONArray(p.getString(KEY, "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Quote(o.getString("text"), o.optString("by", "")))
            }
        } catch (e: Exception) {
            // corrupt data: start with no quotes
        }
        return out
    }

    fun save(p: SharedPreferences, list: List<Quote>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("text", it.text).put("by", it.by)) }
        p.edit().putString(KEY, a.toString()).apply()
    }

    /** A random quote that isn't the one shown last time (unless there's only one). */
    fun pickNext(p: SharedPreferences): Quote? {
        val list = all(p)
        if (list.isEmpty()) return null
        val last = p.getInt(KEY_LAST, -1)
        val candidates = list.indices.filter { it != last || list.size == 1 }
        val idx = candidates.random()
        p.edit().putInt(KEY_LAST, idx).apply()
        return list[idx]
    }
}

/** Text that runs sideways: it reads bottom to top along the height of the view, wrapping into columns. */
class SidewaysText(ctx: Context) : View(ctx) {

    private val d = resources.displayMetrics.density
    private val pad = 6f * d
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 13f * resources.displayMetrics.scaledDensity
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        color = Color.WHITE
    }
    private var layout: StaticLayout? = null

    var body: CharSequence = ""
        set(v) {
            field = v
            build()
            invalidate()
        }

    var textColor: Int
        get() = paint.color
        set(v) {
            paint.color = v
            build()
            invalidate()
        }

    private fun build() {
        val len = height - 2 * pad
        val cols = width - 2 * pad
        if (len <= 0f || cols <= 0f) {
            layout = null
            return
        }
        val maxLines = Math.max(1, (cols / paint.fontSpacing).toInt())
        layout = StaticLayout.Builder.obtain(body, 0, body.length, paint, len.toInt())
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        build()
    }

    override fun onDraw(c: Canvas) {
        val l = layout ?: return
        c.save()
        c.translate(0f, height.toFloat())
        c.rotate(-90f)
        c.translate(pad, pad)
        l.draw(c)
        c.restore()
    }
}

/**
 * Persona-style quote card for the dashboard. The quote runs sideways. A new quote
 * is picked each time the home screen opens. Tap to hide the card, tap the same place
 * to bring it back. Long-press to edit your quotes.
 */
class QuoteCard(
    private val act: Activity,
    private val prefs: SharedPreferences,
    private val onEdit: () -> Unit
) : LinearLayout(act) {

    private val d = act.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()
    private val design = Design.of(prefs)
    private val accent = design.accent ?: design.info
    private val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val cardBg: Drawable = cardBackground(act, design)
    private var hidden = false

    private val tag = TextView(act).apply {
        text = "QUOTE"
        textSize = 9f
        letterSpacing = 0.2f
        typeface = bold
        setTextColor(design.card)
        background = if (design.slant) SlantDrawable(accent, design.card, d)
        else GradientDrawable().apply {
            setColor(accent)
            cornerRadius = d * design.radius
        }
        setPadding(dp(14), dp(3), dp(14), dp(5))
    }
    private val sideways = SidewaysText(act)

    init {
        orientation = VERTICAL
        background = cardBg
        val side = if (design.slant) dp(18) else dp(12)
        setPadding(side, dp(10), side, dp(12))
        isClickable = true
        setOnClickListener { toggleHidden() }
        setOnLongClickListener {
            onEdit()
            true
        }
        addView(tag, LayoutParams(-2, -2))
        addView(sideways, LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })
        shuffle(animated = false)
    }

    private fun toggleHidden() {
        hidden = !hidden
        background = if (hidden) null else cardBg
        val a = if (hidden) 0f else 1f
        tag.animate().alpha(a).setDuration(250).start()
        sideways.animate().alpha(a).setDuration(250).start()
    }

    /** Picks and shows a new quote. Called when the home screen opens and after edits. */
    fun shuffle(animated: Boolean) {
        val q = QuoteStore.pickNext(prefs)
        sideways.body = when {
            q == null -> "No quotes yet. Long-press to add one."
            q.by.isBlank() -> "“${q.text}”"
            else -> "“${q.text}”\n— ${q.by}"
        }
        if (animated && !hidden) {
            sideways.alpha = 0f
            sideways.translationY = dp(14).toFloat()
            sideways.animate().alpha(1f).translationY(0f).setDuration(480).start()
        }
    }
}

/** Overlay listing every quote: tap one to edit, ✕ to delete, + ADD for a new one. */
class QuoteEditor(
    private val act: Activity,
    private val root: FrameLayout,
    private val prefs: SharedPreferences,
    private val onChanged: () -> Unit
) {
    private val d = act.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()
    private val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val design: Design get() = Design.of(prefs)
    private val accent: Int get() = design.accent ?: design.info
    private var overlay: FrameLayout? = null
    private var list: LinearLayout? = null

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
        card.addView(TextView(act).apply {
            text = "QUOTES"
            textSize = 11f
            letterSpacing = 0.2f
            typeface = bold
            setTextColor(design.card)
            background = if (design.slant) SlantDrawable(accent, design.card, d)
            else GradientDrawable().apply {
                setColor(accent)
                cornerRadius = d * design.radius
            }
            setPadding(dp(16), dp(4), dp(16), dp(6))
        }, LinearLayout.LayoutParams(-2, -2))

        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        list = box
        val scroll = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            addView(box)
        }
        card.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(10) })

        val buttons = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(button("+ ADD") { edit(null, null) }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(4) })
        buttons.addView(button("CLOSE") { close() }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(4) })
        card.addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        layer.addView(card, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER).apply {
            setMargins(dp(18), dp(70), dp(18), dp(70))
        })
        root.addView(layer, FrameLayout.LayoutParams(-1, -1))
        overlay = layer
        rebuild()
        layer.animate().alpha(1f).setDuration(180).start()
    }

    fun close() {
        val layer = overlay ?: return
        overlay = null
        list = null
        layer.animate().alpha(0f).setDuration(150).withEndAction { root.removeView(layer) }.start()
    }

    private fun rebuild() {
        val box = list ?: return
        box.removeAllViews()
        val quotes = QuoteStore.all(prefs)
        if (quotes.isEmpty()) {
            box.addView(TextView(act).apply {
                text = "Nothing here yet. Tap + ADD."
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setTextColor(design.muted)
                setPadding(0, dp(18), 0, 0)
            })
        }
        quotes.forEachIndexed { i, q -> box.addView(row(i, q), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }) }
    }

    private fun row(index: Int, q: Quote): View {
        val r = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(design.card2)
                cornerRadius = dp(design.radius).toFloat()
            }
            setPadding(dp(12), dp(10), dp(6), dp(10))
            setOnClickListener { edit(index, q) }
        }
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(act).apply {
            text = "“${q.text}”"
            textSize = 11f
            typeface = bold
            setTextColor(Color.WHITE)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
        if (q.by.isNotBlank()) {
            col.addView(TextView(act).apply {
                text = "— ${q.by}"
                textSize = 9f
                typeface = Typeface.MONOSPACE
                setTextColor(accent)
            })
        }
        r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(TextView(act).apply {
            text = "✕"
            textSize = 14f
            setTextColor(design.muted)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { confirmDelete(index, q) }
        })
        return r
    }

    private fun confirmDelete(index: Int, q: Quote) {
        AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Delete this quote?")
            .setMessage("“${q.text}”")
            .setPositiveButton("Delete") { _, _ ->
                val all = QuoteStore.all(prefs)
                if (index in all.indices) all.removeAt(index)
                QuoteStore.save(prefs, all)
                rebuild()
                onChanged()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Add (existing = null) or edit a quote. */
    private fun edit(index: Int?, existing: Quote?) {
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), 0)
        }
        val text = EditText(act).apply {
            hint = "The quote"
            setText(existing?.text ?: "")
            minLines = 3
            maxLines = 6
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val by = EditText(act).apply {
            hint = "Who said it (optional)"
            setText(existing?.by ?: "")
            isSingleLine = true
        }
        box.addView(text)
        box.addView(by, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val builder = AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (existing == null) "New quote" else "Edit quote")
            .setView(box)
            .setNegativeButton("Cancel", null)
        if (existing != null && index != null) {
            builder.setNeutralButton("Delete") { _, _ -> confirmDelete(index, existing) }
        }
        val dlg = builder.setPositiveButton("Save", null).create()
        dlg.setOnShowListener {
            dlg.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val t = text.text.toString().trim()
                if (t.isEmpty()) {
                    Toast.makeText(act, "Write the quote first", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val all = QuoteStore.all(prefs)
                val q = Quote(t, by.text.toString().trim())
                if (index != null && index in all.indices) all[index] = q else all.add(q)
                QuoteStore.save(prefs, all)
                rebuild()
                onChanged()
                dlg.dismiss()
            }
        }
        dlg.show()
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
        setPadding(dp(10), dp(10), dp(10), dp(10))
        setOnClickListener { onTap() }
    }
}
