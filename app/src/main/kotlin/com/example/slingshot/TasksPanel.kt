package com.example.slingshot

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Calendar
import java.util.Locale
import java.util.UUID

private const val TASK_DIALOG = android.R.style.Theme_DeviceDefault_Dialog_Alert
private val PRIORITY_NAMES = listOf("None", "Low (!)", "Medium (!!)", "High (!!!)")
private val REPEAT_KEYS = listOf("none", "daily", "weekdays", "weekly", "monthly")
private val REPEAT_NAMES = listOf("Never", "Daily", "Weekdays", "Weekly", "Monthly")
private val BUCKET_NAMES = listOf("OVERDUE", "TODAY", "LATER", "NO DATE", "DONE")
private val TABS = listOf("Upcoming", "Overdue", "Completed")

private fun withTime(ms: Long, h: Int, m: Int): Long = Calendar.getInstance().apply {
    timeInMillis = ms
    set(Calendar.HOUR_OF_DAY, h)
    set(Calendar.MINUTE, m)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/**
 * Tasks screen styled after the terminal reference: "My Tasks" header, underlined tabs,
 * a "Create Task" row, square checkboxes, list chips and a bottom add bar.
 */
class TasksPanel(private val act: Activity) {

    private val prefs = act.getSharedPreferences("astral", Context.MODE_PRIVATE)
    private val d = act.resources.displayMetrics.density
    private val mono = Typeface.MONOSPACE
    private val muted: Int get() = Design.of(prefs).muted
    private val danger: Int get() = Design.of(prefs).danger
    private val cardBg: Int get() = Design.of(prefs).card
    private val panelBg: Int get() = Design.of(prefs).panel
    private val mint: Int get() = Theme.accent(prefs)
    private val mintDim: Int get() = Theme.dim(prefs)

    val view: LinearLayout
    var onChanged: (() -> Unit)? = null
    var isOpen = false
        private set

    private var filter = "Upcoming"
    private var query = ""
    private val tabRow = LinearLayout(act)
    private val listsRow = LinearLayout(act)
    private lateinit var listBox: LinearLayout
    private lateinit var countText: TextView
    private lateinit var search: EditText
    private lateinit var quickAdd: EditText

    init {
        TaskStore.ensureLoaded(act)
        TaskStore.addListener { if (isOpen) refresh() else onChanged?.invoke() }
        tabRow.orientation = LinearLayout.HORIZONTAL
        listsRow.orientation = LinearLayout.HORIZONTAL

        view = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Design.of(prefs).shell, 24)
            setPadding(dp(16), dp(14), dp(16), dp(10))
            elevation = dp(30).toFloat()
            visibility = View.GONE
        }

        val header = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            TextView(act).apply {
                text = "My Tasks"
                textSize = 17f
                typeface = Typeface.create(mono, Typeface.BOLD)
                setTextColor(Color.WHITE)
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        countText = TextView(act).apply { textSize = 10.5f; setTextColor(muted); typeface = mono }
        header.addView(countText)
        header.addView(btn("✕") { hide() }, LinearLayout.LayoutParams(dp(32), dp(32)).apply { leftMargin = dp(8) })
        view.addView(header)

        view.addView(tabRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        view.addView(
            View(act).apply { setBackgroundColor(Color.rgb(40, 52, 62)) },
            LinearLayout.LayoutParams(-1, dp(1))
        )

        search = field("Search", "", true)
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                query = s?.toString() ?: ""
                refresh()
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        view.addView(search, lp(dp(10)))

        listBox = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(listBox)
        }
        view.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(6) })

        val chipScroll = HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            addView(listsRow)
        }
        view.addView(chipScroll, lp(dp(8)))

        val addBar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        quickAdd = field("Add item…  try: call mom tomorrow 5pm !! #Work", "", true)
        quickAdd.imeOptions = EditorInfo.IME_ACTION_DONE
        quickAdd.setOnEditorActionListener { _, _, _ -> addFromInput(); true }
        addBar.addView(quickAdd, LinearLayout.LayoutParams(0, -2, 1f))
        addBar.addView(btn("+") { addFromInput() }, LinearLayout.LayoutParams(dp(42), dp(42)).apply { leftMargin = dp(8) })
        view.addView(addBar, lp(dp(10)))

        refresh()
    }

    // ---------------- show / hide ----------------

    fun show() {
        if (isOpen) return
        isOpen = true
        view.visibility = View.VISIBLE
        view.alpha = 0f
        view.translationY = dp(30).toFloat()
        view.animate().alpha(1f).translationY(0f).setDuration(200).start()
        refresh()
    }

    fun hide() {
        if (!isOpen) return
        isOpen = false
        (act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(view.windowToken, 0)
        view.animate().alpha(0f).translationY(dp(30).toFloat()).setDuration(160)
            .withEndAction { view.visibility = View.GONE; view.alpha = 1f; view.translationY = 0f }
            .start()
    }

    // ---------------- helpers ----------------

    private fun dp(v: Int): Int = (v * d).toInt()
    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = top }

    private fun rounded(color: Int, r: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
    }

    private fun btn(label: String, onTap: () -> Unit): TextView = TextView(act).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(mint)
        background = rounded(panelBg, 10)
        setOnClickListener { onTap() }
    }

    private fun caption(label: String): TextView = TextView(act).apply {
        text = label
        textSize = 9f
        letterSpacing = 0.12f
        typeface = mono
        setTextColor(muted)
    }

    private fun field(hintText: String, initial: String, single: Boolean): EditText = EditText(act).apply {
        hint = hintText
        setText(initial)
        setHintTextColor(muted)
        setTextColor(Color.WHITE)
        textSize = 13f
        typeface = mono
        isSingleLine = single
        if (!single) {
            minLines = 2
            gravity = Gravity.TOP
        }
        background = rounded(panelBg, 12)
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }

    private fun prompt(title: String, initial: String, hintText: String, onOk: (String) -> Unit) {
        val input = field(hintText, initial, true)
        AlertDialog.Builder(act, TASK_DIALOG)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("OK") { _, _ ->
                input.text.toString().trim().takeIf { it.isNotEmpty() }?.let(onOk)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun prioColor(p: Int): Int = when (p) {
        1 -> Color.rgb(120, 170, 230)
        2 -> Color.rgb(230, 190, 90)
        3 -> danger
        else -> muted
    }

    private fun requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            act.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
        ) {
            act.requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 77)
        }
    }

    // ---------------- filtering / grouping ----------------

    private fun isOverdue(t: Task): Boolean = !t.done && t.due?.let { Dates.dayDiff(it) < 0 } == true

    /** Tab or list name. Tabs return null so quick-add falls back to Inbox. */
    private fun customFilter(): String? = if (filter in TABS) null else filter

    private fun matches(t: Task, f: String): Boolean = when (f) {
        "Upcoming" -> !t.done && !isOverdue(t)
        "Overdue" -> isOverdue(t)
        "Completed" -> t.done
        else -> t.list == f && !t.done
    }

    /** 0 overdue, 1 today, 2 later, 3 no date, 4 done. */
    private fun bucket(t: Task): Int {
        if (t.done) return 4
        val due = t.due ?: return 3
        val diff = Dates.dayDiff(due)
        return when {
            diff < 0 -> 0
            diff == 0 -> 1
            else -> 2
        }
    }

    private fun visible(): List<Task> {
        val loc = Locale.getDefault()
        val q = query.trim().lowercase(loc)
        val base = if (q.isNotEmpty()) {
            TaskStore.all().filter { it.title.lowercase(loc).contains(q) || it.notes.lowercase(loc).contains(q) }
        } else {
            TaskStore.all().filter { matches(it, filter) }
        }
        return base.sortedWith(
            compareBy<Task>(
                { bucket(it) },
                { it.due ?: Long.MAX_VALUE },
                { -it.priority },
                { it.created }
            )
        )
    }

    // ---------------- rendering ----------------

    fun refresh() {
        if (!::listBox.isInitialized) return
        buildTabs()
        buildLists()
        countText.text = "${TaskStore.all().count { !it.done }} open"

        listBox.removeAllViews()
        if (query.isBlank() && filter != "Completed") listBox.addView(createRow())

        val items = visible()
        if (items.isEmpty()) listBox.addView(emptyView())

        val grouped = filter == "Upcoming" && query.isBlank()
        var last = -1
        for (t in items) {
            val b = bucket(t)
            if (grouped && b != last) {
                last = b
                listBox.addView(caption(BUCKET_NAMES[b]), lp(dp(14)))
            }
            listBox.addView(row(t))
        }
        onChanged?.invoke()
    }

    private fun buildTabs() {
        tabRow.removeAllViews()
        TABS.forEach { name ->
            tabRow.addView(
                tab(name, filter == name) { filter = name; refresh() },
                LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(22) }
            )
        }
    }

    /** Text tab with a short bar under the selected one, like the reference. */
    private fun tab(label: String, selected: Boolean, onTap: () -> Unit): LinearLayout =
        LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener { onTap() }
            addView(TextView(act).apply {
                text = label
                textSize = 12f
                typeface = mono
                setTextColor(if (selected) Color.WHITE else muted)
                setPadding(0, dp(4), 0, dp(8))
            })
            addView(
                View(act).apply { setBackgroundColor(if (selected) Color.WHITE else Color.TRANSPARENT) },
                LinearLayout.LayoutParams(dp(14), dp(2))
            )
        }

    private fun buildLists() {
        listsRow.removeAllViews()
        TaskStore.lists().forEach { name ->
            listsRow.addView(
                listChip(
                    name,
                    TaskStore.all().count { it.list == name && !it.done },
                    filter == name,
                    { filter = name; refresh() },
                    { listMenu(name) }
                ),
                LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) }
            )
        }
        listsRow.addView(
            listChip("+ list", null, false, {
                prompt("New list", "", "List name") { n ->
                    TaskStore.addList(n)
                    filter = n
                    refresh()
                }
            }),
            LinearLayout.LayoutParams(-2, -2)
        )
    }

    private fun listChip(
        label: String,
        count: Int?,
        selected: Boolean,
        onTap: () -> Unit,
        onLong: (() -> Unit)? = null
    ): TextView = TextView(act).apply {
        text = if (count == null) label else "$label $count"
        textSize = 11f
        typeface = mono
        setPadding(dp(11), dp(6), dp(11), dp(6))
        background = rounded(if (selected) mintDim else panelBg, 14)
        setTextColor(if (selected) mint else muted)
        setOnClickListener { onTap() }
        if (onLong != null) setOnLongClickListener { onLong(); true }
    }

    /** A row with a thin divider under it. */
    private fun divided(v: View): LinearLayout = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        addView(v)
        addView(View(act).apply { setBackgroundColor(Color.rgb(30, 42, 51)) }, LinearLayout.LayoutParams(-1, dp(1)))
    }

    private fun createRow(): View {
        val r = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(12), dp(2), dp(12))
            setOnClickListener { editor(null) }
        }
        r.addView(
            TextView(act).apply {
                text = "+"
                textSize = 15f
                gravity = Gravity.CENTER
                typeface = mono
                setTextColor(Color.rgb(200, 210, 220))
                background = GradientDrawable().apply {
                    setStroke(dp(1), muted)
                    cornerRadius = dp(2).toFloat()
                }
            },
            LinearLayout.LayoutParams(dp(22), dp(22))
        )
        r.addView(
            TextView(act).apply {
                text = "Create Task"
                textSize = 13f
                typeface = mono
                setTextColor(muted)
            },
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) }
        )
        return divided(r)
    }

    private fun row(t: Task): View {
        val r = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(12), dp(2), dp(12))
            setOnClickListener { editor(t) }
            setOnLongClickListener { rowMenu(t); true }
        }
        val check = TaskCheck(act, if (t.done) muted else prioColor(t.priority)).apply {
            done = t.done
            setOnClickListener { TaskStore.toggle(t.id) }
        }
        r.addView(check, LinearLayout.LayoutParams(dp(22), dp(22)))

        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(act).apply {
            text = t.title
            textSize = 13f
            typeface = mono
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(if (t.done) muted else Color.WHITE)
            if (t.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        })
        val m = meta(t)
        if (m.isNotEmpty()) {
            col.addView(TextView(act).apply {
                text = m
                textSize = 9.5f
                typeface = mono
                setTextColor(if (bucket(t) == 0) danger else muted)
            })
        }
        r.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) })
        return divided(r)
    }

    private fun meta(t: Task): String {
        val parts = mutableListOf<String>()
        if (t.list != "Inbox") parts.add(t.list)
        if (t.due != null) parts.add(TaskFormat.dueText(t))
        if (t.subtasks.isNotEmpty()) parts.add("${t.subtasks.count { it.done }}/${t.subtasks.size}")
        if (t.repeat != "none") parts.add("↻ " + t.repeat)
        if (t.remindAt != null && !t.done) parts.add("⏰")
        return parts.joinToString("  ·  ")
    }

    private fun emptyView(): TextView = TextView(act).apply {
        text = when {
            query.isNotBlank() -> "No matches"
            filter == "Overdue" -> "Nothing overdue."
            filter == "Completed" -> "Nothing finished yet."
            else -> "Nothing here.\nTap Create Task or type below."
        }
        textSize = 11f
        setTextColor(muted)
        typeface = mono
        gravity = Gravity.CENTER
        setPadding(0, dp(30), 0, 0)
    }

    // ---------------- actions ----------------

    private fun addFromInput() {
        val raw = quickAdd.text.toString()
        if (raw.isBlank()) return
        val t = TaskParser.parse(raw)
        if (t.list.isEmpty()) t.list = customFilter() ?: "Inbox"
        TaskStore.add(t)
        quickAdd.setText("")
    }

    // ---------------- actions ----------------

    private fun listMenu(name: String) {
        if (name == "Inbox") return
        AlertDialog.Builder(act, TASK_DIALOG).setTitle(name)
            .setItems(arrayOf("Rename", "Delete list")) { _, w ->
                if (w == 0) {
                    prompt("Rename list", name, "List name") { n ->
                        TaskStore.renameList(name, n)
                        if (filter == name) filter = n
                        refresh()
                    }
                } else {
                    AlertDialog.Builder(act, TASK_DIALOG)
                        .setTitle("Delete \"$name\"?")
                        .setMessage("Its tasks move to Inbox.")
                        .setPositiveButton("Delete") { _, _ ->
                            TaskStore.deleteList(name)
                            if (filter == name) filter = "All"
                            refresh()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }.show()
    }

    private fun rowMenu(t: Task) {
        val labels = arrayOf(if (t.done) "Mark as not done" else "Mark done", "Edit", "Move to list…", "Duplicate", "Delete")
        AlertDialog.Builder(act, TASK_DIALOG).setTitle(t.title)
            .setItems(labels) { _, w ->
                when (w) {
                    0 -> TaskStore.toggle(t.id)
                    1 -> editor(t)
                    2 -> pickList(t)
                    3 -> TaskStore.add(t.copy(
                        id = UUID.randomUUID().toString(),
                        done = false,
                        doneAt = null,
                        remindAt = null,
                        created = System.currentTimeMillis(),
                        subtasks = t.subtasks.map { it.copy(id = UUID.randomUUID().toString(), done = false) }.toMutableList()
                    ))
                    4 -> confirmDelete(t)
                    else -> {}
                }
            }.show()
    }

    private fun pickList(t: Task) {
        val names = TaskStore.lists().toTypedArray()
        AlertDialog.Builder(act, TASK_DIALOG).setTitle("Move to list")
            .setItems(names) { _, w ->
                t.list = names[w]
                TaskStore.update(t)
            }.show()
    }

    private fun confirmDelete(t: Task) {
        AlertDialog.Builder(act, TASK_DIALOG)
            .setTitle("Delete task?")
            .setMessage(t.title)
            .setPositiveButton("Delete") { _, _ -> TaskStore.delete(t.id) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun remindLabel(ms: Long): String =
        java.text.SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault()).format(java.util.Date(ms))

    private fun pickDateTime(start: Long, onPick: (Long) -> Unit) {
        val c = Calendar.getInstance()
        c.timeInMillis = start
        val dateListener = DatePickerDialog.OnDateSetListener { _, y, m, dd ->
            val timeListener = TimePickerDialog.OnTimeSetListener { _, h, mi ->
                val picked = Calendar.getInstance()
                picked.set(y, m, dd, h, mi, 0)
                picked.set(Calendar.MILLISECOND, 0)
                onPick(picked.timeInMillis)
            }
            TimePickerDialog(act, timeListener, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show()
        }
        DatePickerDialog(act, dateListener, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun optionView(): TextView {
        val v = TextView(act)
        v.textSize = 12f
        v.setTextColor(Color.WHITE)
        v.typeface = mono
        v.setPadding(dp(12), dp(11), dp(12), dp(11))
        v.background = rounded(cardBg, 10)
        return v
    }

    private fun copyOf(existing: Task?): Task {
        if (existing == null) {
            return Task(id = UUID.randomUUID().toString(), title = "", list = customFilter() ?: "Inbox")
        }
        val copy = existing.copy()
        copy.subtasks = existing.subtasks.map { it.copy() }.toMutableList()
        return copy
    }

    // ---- due ----

    private fun pickDue(draft: Task, refresh: () -> Unit) {
        val items = arrayOf("Set date", "Set time", "Clear")
        AlertDialog.Builder(act, TASK_DIALOG).setTitle("Due").setItems(items) { _, w ->
            if (w == 0) setDueDate(draft, refresh)
            else if (w == 1) setDueTime(draft, refresh)
            else clearDue(draft, refresh)
        }.show()
    }

    private fun dateWith(draft: Task, y: Int, m: Int, dd: Int): Long {
        val base = draft.due ?: Dates.dayStart(System.currentTimeMillis())
        val c = Calendar.getInstance()
        c.timeInMillis = base
        c.set(y, m, dd)
        if (!draft.hasTime) {
            c.set(Calendar.HOUR_OF_DAY, 0)
            c.set(Calendar.MINUTE, 0)
        }
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun setDueDate(draft: Task, refresh: () -> Unit) {
        val c = Calendar.getInstance()
        c.timeInMillis = draft.due ?: System.currentTimeMillis()
        val listener = DatePickerDialog.OnDateSetListener { _, y, m, dd ->
            draft.due = dateWith(draft, y, m, dd)
            refresh()
        }
        DatePickerDialog(act, listener, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun setDueTime(draft: Task, refresh: () -> Unit) {
        val c = Calendar.getInstance()
        c.timeInMillis = draft.due ?: System.currentTimeMillis()
        val listener = TimePickerDialog.OnTimeSetListener { _, h, mi ->
            val base = draft.due ?: Dates.dayStart(System.currentTimeMillis())
            draft.due = withTime(base, h, mi)
            draft.hasTime = true
            refresh()
        }
        TimePickerDialog(act, listener, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show()
    }

    private fun clearDue(draft: Task, refresh: () -> Unit) {
        draft.due = null
        draft.hasTime = false
        draft.repeat = "none"
        refresh()
    }

    // ---- editor ----

    private fun editor(existing: Task?) {
        val draft = copyOf(existing)

        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(4))
        }
        val titleField = field("Title", draft.title, true)
        val notesField = field("Notes", draft.notes, false)
        val dyn = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        box.addView(titleField, lp())
        box.addView(notesField, lp(dp(8)))
        box.addView(dyn, lp())

        var render: () -> Unit = {}

        fun option(label: String, value: String, color: Int = Color.WHITE, onTap: () -> Unit) {
            dyn.addView(caption(label), lp(dp(12)))
            dyn.addView(optionView().apply {
                text = value
                setTextColor(color)
                setOnClickListener { onTap() }
            }, lp(dp(3)))
        }

        render = {
            dyn.removeAllViews()

            option("LIST", draft.list) {
                val names = (TaskStore.lists() + "+ New list").toTypedArray()
                AlertDialog.Builder(act, TASK_DIALOG).setTitle("List")
                    .setItems(names) { _, w ->
                        if (w < names.size - 1) {
                            draft.list = names[w]
                            render()
                        } else {
                            prompt("New list", "", "List name") { n ->
                                draft.list = n
                                render()
                            }
                        }
                    }.show()
            }

            option("DUE", if (draft.due == null) "No date" else TaskFormat.dueText(draft)) {
                pickDue(draft) { render() }
            }

            option("REMINDER", draft.remindAt?.let { remindLabel(it) } ?: "None") {
                val items = arrayOf("At due time", "Pick date & time", "None")
                AlertDialog.Builder(act, TASK_DIALOG).setTitle("Reminder")
                    .setItems(items) { _, w ->
                        when (w) {
                            0 -> {
                                val due = draft.due
                                if (due != null) {
                                    draft.remindAt = if (draft.hasTime) due else withTime(due, 9, 0)
                                    render()
                                } else {
                                    pickDateTime(System.currentTimeMillis()) { draft.remindAt = it; render() }
                                }
                            }
                            1 -> pickDateTime(draft.remindAt ?: draft.due ?: System.currentTimeMillis()) {
                                draft.remindAt = it
                                render()
                            }
                            else -> {
                                draft.remindAt = null
                                render()
                            }
                        }
                    }.show()
            }

            option("REPEAT", REPEAT_NAMES[REPEAT_KEYS.indexOf(draft.repeat).coerceAtLeast(0)]) {
                AlertDialog.Builder(act, TASK_DIALOG).setTitle("Repeat")
                    .setItems(REPEAT_NAMES.toTypedArray()) { _, w ->
                        draft.repeat = REPEAT_KEYS[w]
                        if (w != 0 && draft.due == null) {
                            draft.due = Dates.dayStart(System.currentTimeMillis())
                        }
                        render()
                    }.show()
            }

            option("PRIORITY", PRIORITY_NAMES[draft.priority.coerceIn(0, 3)], prioColor(draft.priority)) {
                AlertDialog.Builder(act, TASK_DIALOG).setTitle("Priority")
                    .setItems(PRIORITY_NAMES.toTypedArray()) { _, w ->
                        draft.priority = w
                        render()
                    }.show()
            }

            dyn.addView(caption("SUBTASKS"), lp(dp(12)))
            for (s in draft.subtasks.toList()) {
                val line = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), dp(6), dp(8), dp(6))
                    background = rounded(cardBg, 10)
                }
                line.addView(TextView(act).apply {
                    text = if (s.done) "◉" else "○"
                    textSize = 17f
                    setTextColor(if (s.done) mint else muted)
                    setPadding(dp(2), 0, dp(8), 0)
                    setOnClickListener { s.done = !s.done; render() }
                })
                line.addView(TextView(act).apply {
                    text = s.title
                    textSize = 12f
                    typeface = mono
                    setTextColor(if (s.done) muted else Color.WHITE)
                    if (s.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                }, LinearLayout.LayoutParams(0, -2, 1f))
                line.addView(TextView(act).apply {
                    text = "✕"
                    textSize = 13f
                    setTextColor(muted)
                    setPadding(dp(10), dp(4), dp(4), dp(4))
                    setOnClickListener { draft.subtasks.remove(s); render() }
                })
                dyn.addView(line, lp(dp(4)))
            }

            val subField = field("Add subtask", "", true)
            subField.imeOptions = EditorInfo.IME_ACTION_DONE
            fun addSub() {
                val t = subField.text.toString().trim()
                if (t.isNotEmpty()) {
                    draft.subtasks.add(Subtask(UUID.randomUUID().toString(), t, false))
                    render()
                }
            }
            subField.setOnEditorActionListener { _, _, _ -> addSub(); true }
            val addRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            addRow.addView(subField, LinearLayout.LayoutParams(0, -2, 1f))
            addRow.addView(btn("+") { addSub() }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { leftMargin = dp(6) })
            dyn.addView(addRow, lp(dp(6)))
        }
        render()

        val builder = AlertDialog.Builder(act, TASK_DIALOG)
            .setTitle(if (existing == null) "New task" else "Edit task")
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                val title = titleField.text.toString().trim()
                if (title.isNotEmpty()) draft.title = title
                if (draft.title.isEmpty()) return@setPositiveButton
                draft.notes = notesField.text.toString().trim()
                if (draft.remindAt != null) requestNotifPermission()
                if (existing == null) TaskStore.add(draft) else TaskStore.update(draft)
            }
            .setNegativeButton("Cancel", null)
        if (existing != null) builder.setNeutralButton("Delete") { _, _ -> confirmDelete(existing) }
        builder.show()
    }
}
