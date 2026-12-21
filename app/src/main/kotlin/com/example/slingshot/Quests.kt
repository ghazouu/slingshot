package com.example.slingshot

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private const val QUEST_DIALOG = android.R.style.Theme_DeviceDefault_Dialog_Alert

/**
 * A quest you made yourself.
 * kind: "tasks" (tasks finished), "focus" (focus minutes), "manual" (you tap it when done).
 * Daily quests reset at midnight; one-time quests keep their progress until done.
 */
data class CustomQuest(
    val id: String,
    var title: String,
    var kind: String,
    var target: Int,
    var daily: Boolean,
    var progress: Int = 0,
    var done: Boolean = false,
    var rewarded: Boolean = false,
    var period: String = ""
)

object CustomQuests {
    const val KIND_TASKS = "tasks"
    const val KIND_FOCUS = "focus"
    const val KIND_MANUAL = "manual"
    const val REWARD = 30
    private const val KEY = "custom_quests"

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences("astral", Context.MODE_PRIVATE)

    /** Every saved custom quest, with daily ones rolled over to today. */
    fun all(ctx: Context): MutableList<CustomQuest> {
        val out = mutableListOf<CustomQuest>()
        val raw = prefs(ctx).getString(KEY, null)
        if (raw != null) {
            try {
                val a = JSONArray(raw)
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    out.add(
                        CustomQuest(
                            id = o.getString("id"),
                            title = o.getString("title"),
                            kind = o.optString("kind", KIND_MANUAL),
                            target = o.optInt("target", 1).coerceAtLeast(1),
                            daily = o.optBoolean("daily", false),
                            progress = o.optInt("progress", 0),
                            done = o.optBoolean("done", false),
                            rewarded = o.optBoolean("rewarded", false),
                            period = o.optString("period", "")
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }
        val today = Game.dayKey()
        out.filter { it.daily && it.period != today }.forEach {
            it.period = today
            it.progress = 0
            it.done = false
            it.rewarded = false
        }
        return out
    }

    private fun save(ctx: Context, list: List<CustomQuest>) {
        val a = JSONArray()
        list.forEach { q ->
            a.put(
                JSONObject()
                    .put("id", q.id)
                    .put("title", q.title)
                    .put("kind", q.kind)
                    .put("target", q.target)
                    .put("daily", q.daily)
                    .put("progress", q.progress)
                    .put("done", q.done)
                    .put("rewarded", q.rewarded)
                    .put("period", q.period)
            )
        }
        prefs(ctx).edit().putString(KEY, a.toString()).apply()
    }

    fun upsert(ctx: Context, q: CustomQuest) {
        val list = all(ctx)
        val i = list.indexOfFirst { it.id == q.id }
        if (i >= 0) list[i] = q else list.add(q)
        save(ctx, list)
    }

    fun delete(ctx: Context, id: String) {
        save(ctx, all(ctx).filter { it.id != id })
    }

    /** Tap-to-complete quests. Pays out only the first time per period, so un-ticking can't farm XP. */
    fun toggleManual(ctx: Context, id: String) {
        val list = all(ctx)
        val q = list.firstOrNull { it.id == id && it.kind == KIND_MANUAL } ?: return
        q.done = !q.done
        val pay = q.done && !q.rewarded
        if (pay) q.rewarded = true
        save(ctx, list)
        if (pay) Game.questCleared(ctx, q.title, REWARD)
    }

    /** Called by Game when a task is finished (KIND_TASKS, by = 1) or a focus session ends (KIND_FOCUS, by = minutes). */
    fun onProgress(ctx: Context, kind: String, by: Int) {
        if (by <= 0) return
        val list = all(ctx)
        val paid = mutableListOf<CustomQuest>()
        for (q in list) {
            if (q.kind != kind) continue
            if (!q.done) {
                q.progress += by
                if (q.progress >= q.target) q.done = true
            }
            if (q.done && !q.rewarded) {
                q.rewarded = true
                paid.add(q)
            }
        }
        save(ctx, list)
        paid.forEach { Game.questCleared(ctx, it.title, REWARD) }
    }

    /** Add (existing == null) or edit a quest. Edit also offers Delete. */
    fun editor(act: Activity, existing: CustomQuest?, onChanged: () -> Unit) {
        val prefs = act.getSharedPreferences("astral", Context.MODE_PRIVATE)
        val d = act.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * d).toInt()
        val mono = Typeface.MONOSPACE
        val muted = Color.rgb(140, 153, 170)
        val panel = Color.rgb(16, 25, 32)
        val mint = Theme.accent(prefs)
        val mintDim = Theme.dim(prefs)

        fun rounded(color: Int, r: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(r).toFloat()
        }

        fun caption(s: String) = TextView(act).apply {
            text = s
            textSize = 9f
            letterSpacing = 0.12f
            typeface = mono
            setTextColor(muted)
        }

        fun field(hintText: String, initial: String, numeric: Boolean) = EditText(act).apply {
            hint = hintText
            setText(initial)
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = mono
            isSingleLine = true
            if (numeric) inputType = InputType.TYPE_CLASS_NUMBER
            background = rounded(panel, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        fun choice(label: String, on: Boolean, onTap: () -> Unit) = TextView(act).apply {
            text = label
            textSize = 12f
            typeface = mono
            setTextColor(if (on) mint else Color.WHITE)
            background = rounded(if (on) mintDim else panel, 10)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { onTap() }
        }

        fun lp(top: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = top }

        var kind = existing?.kind ?: KIND_TASKS
        var daily = existing?.daily ?: true

        val nameField = field("e.g. Read 10 pages", existing?.title ?: "", false)
        val targetField = field("Target", (existing?.target ?: 3).toString(), true)
        val dyn = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

        val kinds = listOf(
            "Finish tasks" to KIND_TASKS,
            "Focus minutes" to KIND_FOCUS,
            "Manual check-off" to KIND_MANUAL
        )

        fun render() {
            dyn.removeAllViews()
            dyn.addView(caption("TRACKS"), lp(dp(12)))
            kinds.forEach { (label, key) ->
                dyn.addView(choice(label, kind == key) { kind = key; render() }, lp(dp(4)))
            }
            if (kind != KIND_MANUAL) {
                dyn.addView(caption("TARGET"), lp(dp(12)))
                dyn.addView(targetField, lp(dp(4)))
                dyn.addView(caption("RESETS"), lp(dp(12)))
                listOf("Every day" to true, "Once" to false).forEach { (label, v) ->
                    dyn.addView(choice(label, daily == v) { daily = v; render() }, lp(dp(4)))
                }
            }
        }
        render()

        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(4))
            addView(caption("NAME"))
            addView(nameField, lp(dp(4)))
            addView(dyn, lp(0))
        }

        val builder = AlertDialog.Builder(act, QUEST_DIALOG)
            .setTitle(if (existing == null) "New quest" else "Edit quest")
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
        if (existing != null) {
            builder.setNeutralButton("Delete") { _, _ ->
                delete(act, existing.id)
                onChanged()
            }
        }

        val dlg = builder.create()
        dlg.setOnShowListener {
            dlg.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val title = nameField.text.toString().trim()
                if (title.isEmpty()) {
                    Toast.makeText(act, "Give the quest a name", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                val target = if (kind == KIND_MANUAL) 1
                else (targetField.text.toString().toIntOrNull() ?: 1).coerceIn(1, 999)

                val q = if (existing == null) {
                    CustomQuest(
                        id = UUID.randomUUID().toString(),
                        title = title,
                        kind = kind,
                        target = target,
                        daily = daily,
                        period = if (daily) Game.dayKey() else ""
                    )
                } else {
                    val changedRules = existing.kind != kind || existing.target != target || existing.daily != daily
                    existing.copy(title = title, kind = kind, target = target, daily = daily).also {
                        if (changedRules) {
                            it.progress = 0
                            it.done = false
                            it.rewarded = false
                            it.period = if (daily) Game.dayKey() else ""
                        }
                    }
                }
                upsert(act, q)
                onChanged()
                dlg.dismiss()
            }
        }
        dlg.show()
    }
}
