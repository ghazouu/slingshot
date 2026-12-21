package com.example.slingshot

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    // ---- palette (matched to the reference screenshots) ----
    private val mint: Int get() = Theme.accent(prefs)
    private val mintDim: Int get() = Theme.dim(prefs)
    private val mintDeep: Int get() = Theme.deep(prefs)
    private val dark: Int get() = Design.of(prefs).panel        // panels / dock
    private val panel: Int get() = Design.of(prefs).panel
    private val cardBg: Int get() = Design.of(prefs).card      // cards inside panels
    private val ncBg: Int get() = Design.of(prefs).surface         // notification centre
    private val ncCard: Int get() = Design.of(prefs).card2
    private val muted: Int get() = Design.of(prefs).muted
    private val danger: Int get() = Design.of(prefs).danger
    private val blue: Int get() = Design.of(prefs).info

    private lateinit var root: FrameLayout

    // Dock
    private lateinit var dock: LinearLayout
    private lateinit var logoBtn: IconView
    private lateinit var favPill: LinearLayout
    private lateinit var dockRing: RingView
    private lateinit var dockClock: TextView
    private lateinit var bellBtn: IconView

    // Notification centre
    private lateinit var controlCentre: LinearLayout
    private lateinit var notificationList: LinearLayout
    private lateinit var dndBell: IconView

    // Big dashboard
    private lateinit var dashboard: LinearLayout
    private lateinit var dateText: TextView
    private lateinit var todoWidget: TodoWidget
    private lateinit var personaChoice: PersonaChoice
    private lateinit var quickOpen: QuickOpen
    private lateinit var calendarPanel: CalendarPanel
    private lateinit var fakeWall: FakeWallpaper
    private lateinit var wallLibrary: WallpaperLibraryPanel
    private lateinit var folderMenu: FolderMenu
    private var pendingFolderId: String? = null
    private lateinit var eventWidget: EventCounterWidget
    private lateinit var statsView: StatsView
    private val statNames = arrayOf("BAT", "RAM", "DSK", "VOL")
    private val statLabels = mutableListOf<TextView>()
    private lateinit var tileLine1: TextView
    private lateinit var tileTemp: TextView
    private lateinit var nowPlaying: NowPlayingView
    private lateinit var miniNotifList: LinearLayout

    // Compact home card
    private lateinit var homeCard: LinearLayout
    private lateinit var homeDay: TextView
    private lateinit var homeDate: TextView
    private lateinit var clockFace: AnalogClockView
    private lateinit var batteryView: BatteryView
    private lateinit var uptimeText: TextView
    private lateinit var wakeBars: WakeBars
    private lateinit var screenLine: TextView
    private lateinit var tasksPanel: TasksPanel
    private lateinit var gamePanel: GamePanel
    private lateinit var todoNudge: TodoNudge
    private lateinit var notifPopups: NotificationPopups
    private val popupSigs = HashSet<String>()
    private var popupPrimed = false
    private var launcherVisible = false

    private var currentController: MediaController? = null
    private var lastArt: Bitmap? = null
    private var notifSig = ""

    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var tick = 0

    private var batteryFrac = 0f
    private var charging = false
    private lateinit var boltIcon: IconView
    private var batteryTemp = 0f

    private class AppEntry(
        val label: String,
        val pkg: String,
        val component: ComponentName,
        val icon: Drawable,
        val autoCat: String
    )

    private companion object {
        const val HOST_ID = 1024
        const val REQ_BIND = 41
        const val REQ_CONFIGURE = 42
        const val DIALOG_THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert
    }

    private val prefs by lazy { getSharedPreferences("astral", MODE_PRIVATE) }
    private var homeMode = 1 // 0 = hidden, 1 = compact card, 2 = full dashboard
    private val favSize get() = prefs.getInt("fav_dp", 30)
    private val drawerIcon get() = prefs.getInt("drawer_dp", 42)
    private val maxFavs get() = prefs.getInt("max_favs", 5)
    private val focus by lazy { FocusManager(prefs) }
    private var focusWasOn = false
    private var lastNotifKey: String? = null
    private val iconShape get() = prefs.getInt("icon_shape", 0)
    private fun dockW() = maxOf(56, favSize + 26)
    private var dndShown: Boolean? = null

    // Widgets
    private lateinit var widgetHost: AppWidgetHost
    private lateinit var widgetManager: AppWidgetManager
    private lateinit var widgetsPanel: LinearLayout
    private lateinit var widgetsList: LinearLayout
    private val widgetIds = mutableListOf<Int>()
    private var pendingWidgetId = -1

    // App drawer
    @Volatile
    private var appCache: List<AppEntry>? = null
    private lateinit var drawer: LinearLayout
    private lateinit var drawerSearch: EditText
    private lateinit var drawerGrid: GridView
    private lateinit var drawerCount: TextView
    private lateinit var drawerAdapter: AppAdapter
    private var drawerCat = "All"
    private val catChips = mutableListOf<TextView>()

    private val timeFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            appCache = null
            loadApps { if (drawerOpen()) applyDrawerFilter() }
            rebuildFavourites()
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (::ghostCtl.isInitialized) ghostCtl.onUnlock()
        }
    }

    private val updateRunnable = object : Runnable {
        override fun run() {
            updateClock()
            updateDashboard()
            updateMedia()
            updateNotifications()
            Game.tick(this@MainActivity)
            if (::todoNudge.isInitialized) todoNudge.tick()
            handler.postDelayed(this, 1000)
        }
    }

    private val notificationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateNotifications(true)
            updateMedia()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION

        homeMode = prefs.getInt("home_mode", 1)
        widgetManager = AppWidgetManager.getInstance(this)
        widgetHost = AppWidgetHost(this, HOST_ID)
        Reminders.ensureChannel(this)
        TaskStore.ensureLoaded(this)
        Game.ensureBorn(this)
        CheckIns.install(this)
        Game.listener = { msg, party ->
            if (::ghostCtl.isInitialized) {
                ghostCtl.setGrowth(Game.ghostScale(this))
                if (party) ghostCtl.cheer(msg) else ghostCtl.nudge(msg)
            }
        }

        createInterface()
        loadApps {}

        registerReceiver(
            packageReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addDataScheme("package")
            }
        )

        val filter = IntentFilter(MediaNotificationListener.ACTION_UPDATE)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(notificationReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(notificationReceiver, filter)
        }

        val unlockFilter = IntentFilter(Intent.ACTION_USER_PRESENT)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(unlockReceiver, unlockFilter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(unlockReceiver, unlockFilter)
        }

        handler.postDelayed({ requestNotificationAccess() }, 700)
    }

    // =================================================
    // HELPERS / GEOMETRY
    // =================================================

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun screenW() = resources.displayMetrics.widthPixels
    private fun leftX() = dp(8) + dp(dockW()) + dp(8)
    private fun sideBySide() = leftX() + dp(220) * 2 + dp(8) * 2 <= screenW()
    private fun panelW() =
        if (sideBySide()) dp(220) else minOf(dp(280), screenW() - leftX() - dp(8))
    private fun slot2X() = if (sideBySide()) leftX() + panelW() + dp(8) else leftX()

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    /** Layout params for a full-height panel in slot 1 (dashboard) or slot 2 (notifications/widgets). */
    private fun panelParams(slot2: Boolean) =
        FrameLayout.LayoutParams(panelW(), -1, Gravity.START).apply {
            leftMargin = if (slot2) slot2X() else leftX()
            topMargin = statusBarHeight() + dp(8)
            bottomMargin = dp(16)
        }

    private fun caption(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 8.5f
        letterSpacing = 0.08f
        setTextColor(muted)
        typeface = Typeface.MONOSPACE
    }

    private fun widgetCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = cardBackground(this@MainActivity, Design.of(prefs))
        val side = if (Design.of(prefs).slant) dp(18) else dp(10)
        setPadding(side, dp(8), side, dp(8))
    }

    // =================================================
    // MAIN INTERFACE
    // =================================================

    private fun createInterface() {
        root = FrameLayout(this)
        personaChoice = PersonaChoice(this, root, prefs)
        quickOpen = QuickOpen(this) { showChoice() }
        fakeWall = FakeWallpaper(this, prefs, root)
        fakeWall.showActive(animated = false)
        wallLibrary = WallpaperLibraryPanel(this, prefs, root, fakeWall) { chooseWallpaper() }
        folderMenu = FolderMenu(this, root, prefs)
        calendarPanel = CalendarPanel(this, prefs, root)

        val gestures = SwipeGestures(
            resources.displayMetrics.density,
            { }, // double-tap is handled by QuickOpen (Tasks / Boo's room menu)
            { setHomeMode(if (homeMode == 2) 1 else 2) }, // swipe up: open / close dashboard
            { toggleControlCentre() },                    // swipe down
            { fakeWall.next() },   // swipe left: next wallpaper
            { fakeWall.prev() },   // swipe right: previous wallpaper
            { showGame() },                               // diagonal up
            { Game.brainDump(this) }                      // diagonal down
        )
        root.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_DOWN) {
                lastTouchX = e.rawX
                lastTouchY = e.rawY
            }
            gestures.onTouch(e)
            false
        }
        root.setOnLongClickListener {
            showContextMenu()
            true
        }

        root.addView(
            View(this).apply { setBackgroundColor(0x660B1020.toInt()) },
            FrameLayout.LayoutParams(-1, -1)
        )

        createDock()
        createDashboard()
        createHomeCard()
        createWidgetsPanel()
        createControlCentre()
        createQuickPanel()
        createDrawer()
        createTasksPanel()
        createGamePanel()
        createTodoNudge()
        createNotifPopups()
        applyHomeMode(animate = false)

        setContentView(root)
    }

    // =================================================
    // DOCK  (logo / favourites pill / ring / clock / bell / grid)
    // =================================================

    private fun createDock() {
        dock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = rounded(dark, 26)
            setPadding(dp(6), dp(8), dp(6), dp(8))
            elevation = dp(15).toFloat()
        }

        root.addView(
            dock,
            FrameLayout.LayoutParams(dp(dockW()), -1, Gravity.START).apply {
                leftMargin = dp(8)
                topMargin = statusBarHeight() + dp(8)
                bottomMargin = dp(16)
            }
        )

        // Logo -> toggles the big dashboard
        logoBtn = IconView(this, IconView.LOGO, muted).apply {
            setOnClickListener { toggleDashboard() }
        }
        dock.addView(logoBtn, LinearLayout.LayoutParams(dp(40), dp(40)))

        // Favourites pill (scrolls if the screen is short)
        favPill = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = rounded(cardBg, 20)
            setPadding(dp(4), dp(6), dp(4), dp(6))
            setOnLongClickListener { showFavouritesPicker(); true }
        }
        val favScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(favPill, ViewGroup.LayoutParams(-1, -2))
        }
        dock.addView(
            favScroll,
            LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8); bottomMargin = dp(8) }
        )
        rebuildFavourites()

        // Progress ring (battery)
        dockRing = RingView(this)
        dockRing.setAccent(mint)
        dock.addView(dockRing, LinearLayout.LayoutParams(dp(30), dp(30)))

        dockClock = TextView(this).apply {
            text = "00\n00"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
        }
        dock.addView(dockClock, LinearLayout.LayoutParams(-1, dp(46)))
        wakeBars = WakeBars(this, mint)
        dock.addView(wakeBars, LinearLayout.LayoutParams(dp(30), dp(18)).apply { bottomMargin = dp(4) })

        bellBtn = IconView(this, IconView.BELL, blue).apply {
            setOnClickListener { toggleControlCentre() }
        }
        dock.addView(bellBtn, LinearLayout.LayoutParams(dp(40), dp(38)))

        val widgetsBtn = IconView(this, IconView.WIDGETS, Color.rgb(200, 210, 220)).apply {
            setOnClickListener { toggleWidgets() }
        }
        dock.addView(widgetsBtn, LinearLayout.LayoutParams(dp(40), dp(38)))

        val quick = IconView(this, IconView.SLIDERS, Color.rgb(200, 210, 220)).apply {
            setOnClickListener { toggleQuick() }
        }
        dock.addView(quick, LinearLayout.LayoutParams(dp(40), dp(38)))

        val grid = IconView(this, IconView.GRID, Color.rgb(200, 210, 220)).apply {
            setOnClickListener { showAppDrawer() }
        }
        dock.addView(grid, LinearLayout.LayoutParams(dp(40), dp(38)))

        // Calendar: today's date as a slanted tile in the sidebar
        val calBtn = TextView(this).apply {
            text = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH).toString()
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = cardBackground(this@MainActivity, Design.of(prefs))
            setOnClickListener { showCalendar() }
        }
        dock.addView(calBtn, LinearLayout.LayoutParams(dp(40), dp(38)).apply { topMargin = dp(4) })

        // Boo's cabin: one tap from anywhere
        val cabin = GameIcon(this, "boo").apply {
            setOnClickListener {
                if (gamePanel.isOnTab(2)) gamePanel.hide() else showGame(2)
            }
            setOnLongClickListener { showGame(0); true }
        }
        dock.addView(cabin, LinearLayout.LayoutParams(dp(40), dp(42)))
    }

    private fun updateClock() {
        if (!::dockClock.isInitialized) return
        val now = java.util.Calendar.getInstance()
        dockClock.text = String.format(
            "%02d\n%02d",
            now.get(java.util.Calendar.HOUR_OF_DAY),
            now.get(java.util.Calendar.MINUTE)
        )
    }

    // ---------- favourites ----------

    private fun favKeys(): MutableList<String> =
        prefs.getString("favs", "")!!.split("|").filter { it.isNotEmpty() }.toMutableList()

    private fun saveFavs(list: List<String>) {
        prefs.edit().putString("favs", list.joinToString("|")).apply()
    }

    /** Adds a folder tile to the sidebar. Returns false if the folder no longer exists. */
    private fun addFolderTile(key: String): Boolean {
        val folder = FolderStore.all(prefs).firstOrNull { FolderStore.PREFIX + it.id == key } ?: return false
        val size = dp(favSize)
        val iv = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            val custom = folder.icon?.let { FolderStore.loadIcon(it) }
            setImageBitmap(custom ?: FolderStore.preview(this@MainActivity, folder.apps, size))
            setOnClickListener { folderMenu.show(folder) }
            setOnLongClickListener {
                menuAt(this, listOf<Pair<String, () -> Unit>>(
                    "Open" to { folderMenu.show(folder) },
                    "Rename" to {
                        promptText(this@MainActivity, "Folder name", folder.name) { n ->
                            folder.name = n
                            FolderStore.put(prefs, folder)
                            rebuildFavourites()
                        }
                    },
                    "Change icon" to {
                        pendingFolderId = folder.id
                        startActivityForResult(
                            Intent(Intent.ACTION_PICK, android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
                            4714
                        )
                    },
                    "Edit apps" to { editFolderApps(folder) },
                    "Move up" to { moveFavourite(key, -1) },
                    "Move down" to { moveFavourite(key, 1) },
                    "Delete folder" to {
                        FolderStore.delete(prefs, folder.id)
                        saveFavs(favKeys().filter { it != key })
                        rebuildFavourites()
                    }
                ))
                true
            }
        }
        IconShape.apply(iv, iconShape, cardBg, size)
        favPill.addView(
            iv,
            LinearLayout.LayoutParams(size, size).apply { topMargin = dp(4); bottomMargin = dp(4) }
        )
        return true
    }

    private fun createFolder() {
        promptText(this, "New folder", "") { name ->
            val f = FolderStore.create(prefs, name)
            saveFavs(favKeys() + (FolderStore.PREFIX + f.id))
            rebuildFavourites()
            editFolderApps(f)
        }
    }

    /** Multi-select list of every launchable app; the folder keeps whatever is ticked. */
    private fun editFolderApps(folder: DockFolder) {
        val apps = FolderStore.launchableApps(this)
        val labels = apps.map { it.second }.toTypedArray()
        val checked = BooleanArray(apps.size) { folder.apps.contains(apps[it].first) }
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Apps in ${folder.name}")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Save") { _, _ ->
                folder.apps.clear()
                apps.forEachIndexed { i, a -> if (checked[i]) folder.apps.add(a.first) }
                FolderStore.put(prefs, folder)
                rebuildFavourites()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun rebuildFavourites() {
        if (!::favPill.isInitialized) return
        favPill.removeAllViews()

        val keys = favKeys()
        val valid = mutableListOf<String>()

        keys.forEach { key ->
            if (key.startsWith(FolderStore.PREFIX)) {
                if (addFolderTile(key)) valid.add(key)
                return@forEach
            }
            val cn = ComponentName.unflattenFromString(key) ?: return@forEach
            if (HideStore.isHidden(this, cn.packageName)) {
                valid.add(key)
                return@forEach
            }
            val icon = try {
                packageManager.getActivityIcon(cn)
            } catch (_: Exception) {
                return@forEach // app uninstalled
            }
            valid.add(key)

            val iv = ImageView(this).apply {
                setImageDrawable(icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setOnClickListener { launchComponent(cn) }
                setOnLongClickListener {
                    menuAt(
                        this,
                        listOf<Pair<String, () -> Unit>>(
                            "Open" to { launchComponent(cn) },
                            "Move up" to { moveFavourite(key, -1) },
                            "Move down" to { moveFavourite(key, 1) },
                            "Remove from favourites" to { toggleFavourite(key) }
                        )
                    )
                    true
                }
            }
            IconShape.apply(iv, iconShape, cardBg, dp(favSize))
            favPill.addView(
                iv,
                LinearLayout.LayoutParams(dp(favSize), dp(favSize)).apply { topMargin = dp(4); bottomMargin = dp(4) }
            )
        }

        if (valid.size != keys.size) saveFavs(valid)

        if (valid.size < maxFavs) {
            val plus = IconView(this, IconView.PLUS, muted).apply {
                setOnClickListener {
                    menuAt(this, listOf<Pair<String, () -> Unit>>(
                        "Add app" to { showFavouritesPicker() },
                        "Add folder" to { createFolder() }
                    ))
                }
            }
            favPill.addView(plus, LinearLayout.LayoutParams(dp(favSize), dp(favSize)).apply {
                topMargin = dp(2); bottomMargin = dp(2)
            })
        }
    }

    /** Swaps a sidebar item with its neighbour. delta -1 = up, +1 = down. */
    private fun moveFavourite(key: String, delta: Int) {
        val list = favKeys()
        val i = list.indexOf(key)
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        val tmp = list[i]
        list[i] = list[j]
        list[j] = tmp
        saveFavs(list)
        rebuildFavourites()
    }

    private fun toggleFavourite(key: String) {
        val list = favKeys()
        if (!list.remove(key)) {
            if (list.size >= maxFavs) {
                Toast.makeText(this, "Up to $maxFavs favourites", Toast.LENGTH_SHORT).show()
                return
            }
            list.add(key)
        }
        saveFavs(list)
        rebuildFavourites()
    }

    private fun showFavouritesPicker() {
        val apps = appCache
        if (apps == null) {
            loadApps { showFavouritesPicker() }
            return
        }

        val selected = LinkedHashSet(favKeys())
        val keys = apps.map { it.component.flattenToString() }
        val labels = apps.map { it.label }.toTypedArray()
        val checked = BooleanArray(keys.size) { selected.contains(keys[it]) }

        AlertDialog.Builder(this, DIALOG_THEME)
            .setTitle("Favourite apps (max $maxFavs)")
            .setMultiChoiceItems(labels, checked) { dlg: DialogInterface, which: Int, on: Boolean ->
                if (on) {
                    if (selected.size >= maxFavs) {
                        (dlg as AlertDialog).listView.setItemChecked(which, false)
                        Toast.makeText(this, "Up to $maxFavs favourites", Toast.LENGTH_SHORT).show()
                    } else {
                        selected.add(keys[which])
                    }
                } else {
                    selected.remove(keys[which])
                }
            }
            .setPositiveButton("Save") { _, _ ->
                saveFavs(selected.toList())
                rebuildFavourites()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- panels ----------

    private fun showPanel(v: View) {
        v.visibility = View.VISIBLE
        v.alpha = 0f
        v.scaleX = 0.96f
        v.scaleY = 0.96f
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start()
    }

    private fun hidePanel(v: View) {
        v.animate()
            .alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(140)
            .withEndAction {
                v.visibility = View.GONE
                v.alpha = 1f; v.scaleX = 1f; v.scaleY = 1f
            }
            .start()
    }

    /** Logo / menu: hidden -> compact card -> full dashboard -> hidden. */
    private fun toggleDashboard() {
        setHomeMode(when (homeMode) { 1 -> 2; 2 -> 0; else -> 1 })
    }

    private fun setHomeMode(mode: Int, animate: Boolean = true) {
        homeMode = mode
        prefs.edit().putInt("home_mode", mode).apply()
        applyHomeMode(animate)
    }

    private fun applyHomeMode(animate: Boolean) {
        logoBtn.tint = if (homeMode == 2) mint else muted
        fun sync(v: View, show: Boolean) {
            if (show) {
                if (v.visibility != View.VISIBLE) {
                    if (animate) showPanel(v) else v.visibility = View.VISIBLE
                }
            } else if (v.visibility == View.VISIBLE) {
                if (animate) hidePanel(v) else v.visibility = View.GONE
            }
        }
        sync(dashboard, homeMode == 2)
        sync(homeCard, homeMode == 1)
    }

    // ---------- DND ----------

    private fun dndOn(): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        val f = nm.currentInterruptionFilter
        return f != NotificationManager.INTERRUPTION_FILTER_ALL &&
            f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    private fun updateDndButton() {
        if (!::dndBell.isInitialized) return
        val on = dndOn()
        if (dndShown == on) return
        dndShown = on
        dndBell.tint = if (on) mint else muted
    }

    private fun toggleDnd() {
        val nm = getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            Toast.makeText(this, "Allow Do Not Disturb access", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return
        }
        nm.setInterruptionFilter(
            if (dndOn()) NotificationManager.INTERRUPTION_FILTER_ALL
            else NotificationManager.INTERRUPTION_FILTER_PRIORITY
        )
        dndShown = null
        handler.postDelayed({ updateDndButton() }, 200)
    }

    // =================================================
    // HOME DASHBOARD (big panel, like screenshot 1)
    // =================================================

    private fun createDashboard() {
        dashboard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Design.of(prefs).homeCard, 24)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            elevation = dp(10).toFloat()
        }
        root.addView(dashboard, panelParams(false))

        // ----- top section (flexible height) -----
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        dashboard.addView(top, LinearLayout.LayoutParams(-1, 0, 1f))

        val leftCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val rightCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        top.addView(leftCol, LinearLayout.LayoutParams(0, -1, 1f))
        top.addView(rightCol, LinearLayout.LayoutParams(0, -1, 1f).apply { leftMargin = dp(6) })

        // Avatar card
        val avatarCard = widgetCard().apply { gravity = Gravity.CENTER_HORIZONTAL }
        val ghost = GhostView(this).apply {
            setOnClickListener { ghostCtl.tap() }
            setOnLongClickListener { showGame(); true }
        }
        avatarCard.addView(ghost, LinearLayout.LayoutParams(-1, 0, 1f))
        val ghostSays = TextView(this).apply {
            text = "chill"
            textSize = 8.5f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(muted)
            typeface = Typeface.MONOSPACE
        }
        avatarCard.addView(ghostSays, LinearLayout.LayoutParams(-1, -2))
        ghostCtl = GhostController(ghost, ghostSays, handler, resources.displayMetrics.density,
            prefs, { batteryFrac }, { charging })
        ghostCtl.setGrowth(Game.ghostScale(this))
        leftCol.addView(avatarCard, LinearLayout.LayoutParams(-1, 0, 0.85f))

        // Stats card (4 sliders)
        val statsCard = widgetCard()
        statsCard.addView(caption("Stats"))
        statsView = StatsView(this)
        statsCard.addView(statsView, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })

        val statColors = intArrayOf(
            Color.rgb(110, 150, 230), Color.rgb(190, 90, 230),
            Color.rgb(60, 190, 190), Color.rgb(110, 230, 160)
        )
        val legend = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        statNames.forEachIndexed { i, n ->
            val t = TextView(this).apply {
                text = n
                textSize = 7f
                gravity = Gravity.CENTER
                setTextColor(statColors[i])
                typeface = Typeface.MONOSPACE
            }
            statLabels.add(t)
            legend.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        }
        statsCard.addView(legend, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        screenLine = TextView(this).apply {
            textSize = 8.5f
            setTextColor(muted)
            typeface = Typeface.MONOSPACE
            maxLines = 3
        }
        statsCard.addView(screenLine, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        leftCol.addView(statsCard, LinearLayout.LayoutParams(-1, 0, 1.5f).apply { topMargin = dp(6) })

        // Date card
        val dateCard = widgetCard().apply { gravity = Gravity.CENTER_VERTICAL }
        dateText = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
        }
        dateCard.addView(dateText)
        rightCol.addView(dateCard, LinearLayout.LayoutParams(-1, 0, 0.6f))

        // One-line scratchpad
        val scratchCard = widgetCard()
        scratchCard.addView(caption("Scratch"))
        val scratchPad = EditText(this).apply {
            hint = "jot something…"
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.MONOSPACE
            isSingleLine = true
            background = null
            setPadding(0, dp(2), 0, 0)
            setText(prefs.getString("scratch", "") ?: "")
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    prefs.edit().putString("scratch", s?.toString() ?: "").apply()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        scratchCard.addView(scratchPad, LinearLayout.LayoutParams(-1, -2))
        rightCol.addView(scratchCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        // Todo card
        // Todo card lives in TodoWidget.kt
        todoWidget = TodoWidget(this, prefs) { showTasks() }
        rightCol.addView(todoWidget, LinearLayout.LayoutParams(-1, 0, 1.25f).apply { topMargin = dp(6) })
        updateTodoCard()

        // Device tile (where the screenshot has weather; no network/location needed)
        val tile = widgetCard().apply { gravity = Gravity.CENTER_VERTICAL }
        tileLine1 = TextView(this).apply {
            textSize = 9.5f
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
            maxLines = 1
        }
        val tileRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tileTemp = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
        }
        tileRow.addView(tileTemp, LinearLayout.LayoutParams(0, -2, 1f))
        boltIcon = IconView(this, IconView.BOLT, blue)
        tileRow.addView(boltIcon, LinearLayout.LayoutParams(dp(30), dp(30)))
        tile.addView(tileLine1)
        tile.addView(tileRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        rightCol.addView(tile, LinearLayout.LayoutParams(-1, 0, 0.95f).apply { topMargin = dp(6) })

        // Event countdown card lives in EventCounter.kt
        eventWidget = EventCounterWidget(this, prefs)
        rightCol.addView(eventWidget, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(6) })

        // ----- now playing (NowPlayingView.kt) -----
        nowPlaying = NowPlayingView(
            this,
            accent = { mint },
            onToggle = { togglePlayback() },
            onPrev = { currentController?.transportControls?.skipToPrevious() },
            onNext = { currentController?.transportControls?.skipToNext() }
        )
        dashboard.addView(nowPlaying, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        // ----- notifications card -----
        val notifCard = widgetCard().apply { setOnClickListener { toggleControlCentre() } }
        val nHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        nHead.addView(
            TextView(this).apply {
                text = "Notifications"
                textSize = 10f
                setTextColor(Color.WHITE)
                typeface = Typeface.MONOSPACE
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        nHead.addView(
            IconView(this, IconView.LIST, muted).apply { setOnClickListener { clearAllNotifications() } },
            LinearLayout.LayoutParams(dp(22), dp(22))
        )
        notifCard.addView(nHead)
        miniNotifList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        notifCard.addView(miniNotifList, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        dashboard.addView(notifCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    }

    // =================================================
    // COMPACT HOME CARD (like screenshot 2)
    // =================================================

    private fun createHomeCard() {
        homeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Design.of(prefs).homeCard, 20)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            elevation = dp(10).toFloat()
            setOnClickListener { setHomeMode(2) }
            setOnLongClickListener { showGame(); true }
        }
        root.addView(
            homeCard,
            FrameLayout.LayoutParams(
                minOf(dp(230), screenW() - leftX() - dp(8)), -2,
                Gravity.BOTTOM or Gravity.START
            ).apply {
                leftMargin = leftX()
                bottomMargin = dp(16)
            }
        )

        homeDay = TextView(this).apply {
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
        }
        homeDate = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val head = FrameLayout(this)
        val headCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headCol.addView(homeDay, LinearLayout.LayoutParams(-1, -2))
        headCol.addView(homeDate, LinearLayout.LayoutParams(-1, -2))
        head.addView(headCol, FrameLayout.LayoutParams(-1, -2).apply {
            leftMargin = dp(24); rightMargin = dp(24)
        })
        head.addView(
            TextView(this).apply {
                text = "✕"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(muted)
                setOnClickListener { setHomeMode(0) }
            },
            FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.END)
        )
        homeCard.addView(head, LinearLayout.LayoutParams(-1, -2))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        clockFace = AnalogClockView(this)
        row.addView(clockFace, LinearLayout.LayoutParams(0, -1, 1f))
        batteryView = BatteryView(this)
        row.addView(batteryView, LinearLayout.LayoutParams(dp(58), -1).apply { leftMargin = dp(8) })
        homeCard.addView(row, LinearLayout.LayoutParams(-1, dp(104)).apply { topMargin = dp(8) })

        val up = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(cardBg, 14)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        up.addView(View(this).apply { setBackgroundColor(blue) }, LinearLayout.LayoutParams(dp(2), dp(30)))

        val upCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }
        upCol.addView(TextView(this).apply {
            text = "Uptime"
            textSize = 9f
            setTextColor(blue)
            typeface = Typeface.MONOSPACE
        })
        uptimeText = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
        }
        upCol.addView(uptimeText)
        up.addView(upCol, LinearLayout.LayoutParams(0, -2, 1f))

        val wifi = IconView(this, IconView.WIFI, mint).apply {
            background = rounded(mintDeep, 12)
            setOnClickListener { toggleQuick() }
        }
        up.addView(wifi, LinearLayout.LayoutParams(dp(34), dp(34)))
        homeCard.addView(up, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }

    // =================================================
    // DASHBOARD UPDATES
    // =================================================

    private fun readBattery() {
        val bat = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val scale = bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        batteryFrac = if (scale > 0) level / scale.toFloat() else 0f
        val st = bat.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        charging = st == BatteryManager.BATTERY_STATUS_CHARGING ||
            st == BatteryManager.BATTERY_STATUS_FULL
        batteryTemp = bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
    }

    private fun updateDashboard() {
        if (!::dashboard.isInitialized) return
        updateDndButton()
        tickFocus()
        if (tick % 60 == 0) refreshScreenTime()

        val now = java.util.Date()
        val loc = java.util.Locale.getDefault()
        dateText.text = java.text.SimpleDateFormat("EEEE\nd MMMM", loc).format(now)
        homeDay.text = java.text.SimpleDateFormat("EEEE", loc).format(now)
        homeDate.text = java.text.SimpleDateFormat("d MMMM yyyy", loc).format(now)
        clockFace.invalidate()

        val upMinutes = SystemClock.elapsedRealtime() / 60000
        uptimeText.text = "${upMinutes / 1440}d ${(upMinutes % 1440) / 60}h ${upMinutes % 60}m"

        if (tick++ % 5 == 0) {
            readBattery()

            val mi = ActivityManager.MemoryInfo()
            (getSystemService(ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
            val ram = 1f - mi.availMem / mi.totalMem.toFloat()

            val fs = StatFs(Environment.getDataDirectory().path)
            val disk = 1f - fs.availableBytes / fs.totalBytes.toFloat()

            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val vol = am.getStreamVolume(AudioManager.STREAM_MUSIC) / maxVol.toFloat()

            statsView.values = floatArrayOf(batteryFrac, ram, disk, vol)
            statsView.invalidate()
            statLabels.forEachIndexed { i, t ->
                t.text = statNames[i] + "\n" + (statsView.values[i] * 100).toInt() + "%"
            }

            batteryView.update(batteryFrac, charging)
            ChargeAlert.check(prefs, batteryFrac, charging)?.let {
                if (::ghostCtl.isInitialized) ghostCtl.nudge(it)
            }
            if (!focus.active()) dockRing.update(batteryFrac)

            tileLine1.text = if (charging) "Charging" else "Battery ${(batteryFrac * 100).toInt()}%"
            if (::boltIcon.isInitialized) boltIcon.visibility = if (charging) View.VISIBLE else View.INVISIBLE
            tileTemp.text = "${batteryTemp.toInt()}°C"
            if (::ghostCtl.isInitialized) ghostCtl.updateMood()
        }
    }

    // ---------- todo ----------

    private val todos by lazy { TodoManager(this, prefs) { updateTodoCard() } }

    private fun updateTodoCard() {
        if (::todoWidget.isInitialized) todoWidget.refresh()
    }

    // =================================================
    // QUICK SHORTCUTS (settings tiles + volume)
    // =================================================

    private class QTile(val box: LinearLayout, val icon: IconView, val state: (() -> Boolean)?)

    private lateinit var quickPanel: LinearLayout
    private lateinit var quickSeek: SeekBar
    private val quickTiles = mutableListOf<QTile>()
    private var torchOn = false
    private var torchId: String? = null

    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchId) {
                torchOn = enabled
                refreshQuickTiles()
            }
        }
    }

    private fun go(intent: Intent) {
        hideQuick()
        try {
            startActivity(intent)
        } catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
        }
    }

    private fun airplaneOn(): Boolean =
        Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1

    private fun toggleTorch() {
        val id = torchId
        if (id == null) {
            Toast.makeText(this, "No flashlight on this device", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            (getSystemService(CAMERA_SERVICE) as CameraManager).setTorchMode(id, !torchOn)
        } catch (_: Exception) {}
    }

    private fun refreshQuickTiles() {
        quickTiles.forEach { t ->
            val on = t.state?.invoke() ?: false
            t.box.background = rounded(if (on) mintDim else ncCard, 14)
            t.icon.tint = if (on) mint else Color.rgb(200, 210, 220)
        }
    }

    private fun createQuickPanel() {
        quickPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(ncBg, 24)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            elevation = dp(28).toFloat()
            visibility = View.GONE
        }
        root.addView(quickPanel, panelParams(true))

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            TextView(this).apply {
                text = "Shortcuts"
                textSize = 14f
                setTextColor(Color.WHITE)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        header.addView(TextView(this).apply {
            text = "✕"
            textSize = 17f
            setTextColor(muted)
            setOnClickListener { hideQuick() }
        })
        quickPanel.addView(header)

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(body)
        quickPanel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(10) })

        // volume slider
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        body.addView(caption("Media volume"))
        quickSeek = SeekBar(this).apply {
            max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            progress = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            progressTintList = ColorStateList.valueOf(mint)
            thumbTintList = ColorStateList.valueOf(mint)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) am.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        body.addView(quickSeek, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(4); bottomMargin = dp(10)
        })

        // flashlight (needs no permission)
        try {
            val cm = getSystemService(CAMERA_SERVICE) as CameraManager
            torchId = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            cm.registerTorchCallback(torchCb, handler)
        } catch (_: Exception) {}

        fun tile(label: String, kind: Int, state: (() -> Boolean)?, action: () -> Unit): View {
            val icon = IconView(this, kind, muted)
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
                setOnClickListener {
                    action()
                    handler.postDelayed({ refreshQuickTiles() }, 400)
                }
            }
            box.addView(icon, LinearLayout.LayoutParams(dp(26), dp(26)))
            box.addView(TextView(this).apply {
                text = label
                textSize = 10.5f
                maxLines = 1
                setTextColor(Color.WHITE)
                typeface = Typeface.MONOSPACE
                setPadding(0, dp(4), 0, 0)
            })
            quickTiles.add(QTile(box, icon, state))
            return box
        }

        val internet =
            if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            else Intent(Settings.ACTION_WIFI_SETTINGS)

        val tiles = listOf(
            tile("Wi-Fi", IconView.WIFI, null) { go(internet) },
            tile("Bluetooth", IconView.BLUETOOTH, null) { go(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            tile("Airplane", IconView.PLANE, { airplaneOn() }) { go(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) },
            tile("Mobile data", IconView.SIGNAL, null) { go(Intent(Settings.ACTION_WIRELESS_SETTINGS)) },
            tile("Location", IconView.PIN, null) { go(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
            tile("Do Not Disturb", IconView.MOON, { dndOn() }) { toggleDnd() },
            tile("Flashlight", IconView.BOLT, { torchOn }) { toggleTorch() },
            tile("Focus", IconView.FOCUS, { focus.active() }) { toggleFocus() },
            tile("Display", IconView.SUN, null) { go(Intent(Settings.ACTION_DISPLAY_SETTINGS)) },
            tile("Sound", IconView.SPEAKER, null) { go(Intent(Settings.ACTION_SOUND_SETTINGS)) },
            tile("All settings", IconView.GEAR, null) { go(Intent(Settings.ACTION_SETTINGS)) }
        )

        tiles.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { i, v ->
                row.addView(v, LinearLayout.LayoutParams(0, dp(70), 1f).apply {
                    if (i == 0) rightMargin = dp(3) else leftMargin = dp(3)
                })
            }
            body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
        refreshQuickTiles()
    }

    private fun toggleQuick() {
        if (quickPanel.visibility == View.VISIBLE) {
            hideQuick()
            return
        }
        closeWidgets()
        hideControlCentre()
        if (drawerOpen()) hideAppDrawer()

        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        quickSeek.progress = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        refreshQuickTiles()
        showPanel(quickPanel)
    }

    private fun hideQuick() {
        if (!::quickPanel.isInitialized || quickPanel.visibility != View.VISIBLE) return
        hidePanel(quickPanel)
    }

    private lateinit var ghostCtl: GhostController

    // =================================================
    // NOTIFICATION CENTRE (right panel, like screenshot 1)
    // =================================================

    private fun createControlCentre() {
        controlCentre = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(ncBg, 24)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            elevation = dp(28).toFloat()
            visibility = View.GONE
        }
        root.addView(controlCentre, panelParams(true))

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            TextView(this).apply {
                text = "Notification Center"
                textSize = 14f
                setTextColor(Color.WHITE)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        dndBell = IconView(this, IconView.BELL, muted).apply { setOnClickListener { toggleDnd() } }
        header.addView(dndBell, LinearLayout.LayoutParams(dp(30), dp(30)))
        header.addView(
            IconView(this, IconView.LIST, muted).apply { setOnClickListener { clearAllNotifications() } },
            LinearLayout.LayoutParams(dp(30), dp(30))
        )
        controlCentre.addView(header)

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        notificationList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(notificationList)
        controlCentre.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(10) })
    }
    private fun toggleControlCentre() {
        if (controlCentre.visibility == View.VISIBLE) {
            hideControlCentre()
        } else {
            closeWidgets()
            hideQuick()
            if (drawerOpen()) hideAppDrawer()
            showPanel(controlCentre)
            updateNotifications(true)
        }
    }

    private fun hideControlCentre() {
        if (!::controlCentre.isInitialized || controlCentre.visibility != View.VISIBLE) return
        hidePanel(controlCentre)
    }

    private fun clearAllNotifications() {
        MediaNotificationListener.instance?.cancelAllNotifications()
        handler.postDelayed({ updateNotifications(true) }, 300)
    }

    private fun appIconFor(pkg: String): Drawable? =
        try { packageManager.getApplicationIcon(pkg) } catch (_: Exception) { null }

    private fun appLabelFor(pkg: String): String =
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { pkg }

    private fun timeAgo(t: Long): String {
        val m = (System.currentTimeMillis() - t) / 60000
        return when {
            m < 1 -> "now"
            m < 60 -> "${m}m"
            m < 1440 -> "${m / 60}h"
            else -> "${m / 1440}d"
        }
    }

    private fun updateNotifications(force: Boolean = false) {
        if (!::notificationList.isInitialized || !::miniNotifList.isInitialized) return

        val list = MediaNotificationListener.instance?.getRecentNotifications() ?: emptyList()
        val sig = list.joinToString("|") { it.key + it.postTime } + "@" + System.currentTimeMillis() / 60000
        if (!force && sig == notifSig) return
        notifSig = sig

        // Side popup for every new notification (NotificationPopups.kt)
        if (::notifPopups.isInitialized && MediaNotificationListener.instance != null) {
            val firstLook = !popupPrimed
            popupPrimed = true
            if (popupSigs.size > 300) popupSigs.clear()
            for (sbn in list) {
                val ex = sbn.notification.extras
                val sig = sbn.key + "|" + ex?.getCharSequence(Notification.EXTRA_TITLE) +
                    "|" + ex?.getCharSequence(Notification.EXTRA_TEXT)
                if (popupSigs.add(sig) && !firstLook && shouldPop(sbn)) notifPopups.push(sbn)
            }
        }

        val fresh = list.firstOrNull { (it.notification.flags and Notification.FLAG_ONGOING_EVENT) == 0 }
        if (fresh != null) {
            val k = fresh.key + fresh.postTime
            if (lastNotifKey != null && k != lastNotifKey && ::ghostCtl.isInitialized) {
                ghostCtl.onNotification(appLabelFor(fresh.packageName))
            }
            lastNotifKey = k
        }

        bellBtn.tint = if (list.isEmpty()) muted else blue

        // Notification Center cards
        notificationList.removeAllViews()
        if (list.isEmpty()) {
            notificationList.addView(emptyText("No notifications yet"))
        } else {
            list.forEach { sbn ->
                notificationList.addView(
                    bigNotifCard(sbn),
                    LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
                )
            }
        }

        // Mini list on the dashboard
        miniNotifList.removeAllViews()
        if (list.isEmpty()) {
            miniNotifList.addView(emptyText("Nothing new"))
        } else {
            list.take(2).forEach { sbn ->
                miniNotifList.addView(
                    miniNotifRow(sbn),
                    LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) }
                )
            }
        }
    }

    private fun emptyText(msg: String) = TextView(this).apply {
        text = msg
        textSize = 11f
        setTextColor(muted)
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
        setPadding(0, dp(14), 0, dp(14))
    }

    private fun bigNotifCard(sbn: StatusBarNotification): View {
        val extras = sbn.notification.extras
        val appName = appLabelFor(sbn.packageName)
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: appName
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(ncCard, 14)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { openNotification(sbn) }
            setOnLongClickListener { dismissNotification(sbn); true }
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(ImageView(this).apply { setImageDrawable(appIconFor(sbn.packageName)) },
            LinearLayout.LayoutParams(dp(18), dp(18)).apply { rightMargin = dp(6) })
        head.addView(TextView(this).apply {
            this.text = appName
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(TextView(this).apply {
            this.text = timeAgo(sbn.postTime)
            textSize = 10f
            setTextColor(muted)
            typeface = Typeface.MONOSPACE
        })
        card.addView(head)

        card.addView(TextView(this).apply {
            this.text = title
            textSize = 12f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, dp(4), 0, 0)
        })
        if (text.isNotEmpty()) {
            card.addView(TextView(this).apply {
                this.text = text
                textSize = 11f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(Color.rgb(190, 200, 212))
                typeface = Typeface.MONOSPACE
            })
        }
        return card
    }

    private fun miniNotifRow(sbn: StatusBarNotification): View {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: appLabelFor(sbn.packageName)
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Color.rgb(16, 26, 32), 10)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener { openNotification(sbn) }
            setOnLongClickListener { dismissNotification(sbn); true }
        }
        row.addView(ImageView(this).apply { setImageDrawable(appIconFor(sbn.packageName)) },
            LinearLayout.LayoutParams(dp(22), dp(22)))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, dp(6), 0)
        }
        col.addView(TextView(this).apply {
            this.text = title
            textSize = 10.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.WHITE)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        })
        if (text.isNotEmpty()) {
            col.addView(TextView(this).apply {
                this.text = text
                textSize = 9.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(muted)
                typeface = Typeface.MONOSPACE
            })
        }
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            this.text = timeFmt.format(java.util.Date(sbn.postTime))
            textSize = 8.5f
            setTextColor(muted)
            typeface = Typeface.MONOSPACE
        })
        return row
    }

    private fun openNotification(sbn: StatusBarNotification) {
        hideControlCentre()
        val pi = sbn.notification.contentIntent
        if (pi != null) {
            try { pi.send() } catch (_: PendingIntent.CanceledException) {}
        } else {
            packageManager.getLaunchIntentForPackage(sbn.packageName)?.let {
                startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        if ((sbn.notification.flags and Notification.FLAG_AUTO_CANCEL) != 0) {
            MediaNotificationListener.instance?.cancelNotification(sbn.key)
        }
    }

    private fun dismissNotification(sbn: StatusBarNotification) {
        if (sbn.isClearable) {
            MediaNotificationListener.instance?.cancelNotification(sbn.key)
            handler.postDelayed({ updateNotifications(true) }, 250)
        }
    }

    private fun requestNotificationAccess() {
        val enabled = Settings.Secure.getString(
            contentResolver, "enabled_notification_listeners"
        )?.contains(packageName) == true

        if (enabled) return

        AlertDialog.Builder(this, DIALOG_THEME)
            .setTitle("Enable Notification Access")
            .setMessage("Astral needs notification access to display notifications and control active media.")
            .setPositiveButton("Open Settings") { _, _ ->
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            .setNegativeButton("Later", null)
            .show()
    }

    // =================================================
    // MEDIA
    // =================================================

    /** The pinned music app's session if one is chosen, otherwise whichever session is playing. */
    private fun findActiveMediaController(): MediaController? {
        return try {
            val manager = getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager
            val component = ComponentName(this, MediaNotificationListener::class.java)
            val sessions = manager.getActiveSessions(component)
            val pinned = prefs.getString("music_pkg", null)
            if (pinned != null) {
                sessions.firstOrNull { it.packageName == pinned }
            } else {
                sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                    ?: sessions.firstOrNull()
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Lets you choose which app drives the now-playing card and the sidebar bars. */
    private fun chooseMusicApp() {
        val apps = FolderStore.launchableApps(this)
        val labels = (listOf("Auto (any app)") + apps.map { it.second }).toTypedArray()
        val current = prefs.getString("music_pkg", null)
        val checked = if (current == null) 0 else apps.indexOfFirst {
            ComponentName.unflattenFromString(it.first)?.packageName == current
        } + 1
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Music app")
            .setSingleChoiceItems(labels, checked) { dlg, which ->
                val pkg = if (which == 0) null
                else ComponentName.unflattenFromString(apps[which - 1].first)?.packageName
                val e = prefs.edit()
                if (pkg == null) e.remove("music_pkg") else e.putString("music_pkg", pkg)
                e.apply()
                updateMedia()
                dlg.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun fmtTime(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return String.format("%02d:%02d", s / 60, s % 60)
    }

    private fun togglePlayback() {
        val c = currentController ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls?.pause()
        else c.transportControls?.play()
        handler.postDelayed({ updateMedia() }, 300)
    }

    private fun updateMedia() {
        if (!::nowPlaying.isInitialized) return
        currentController = findActiveMediaController()
        val c = currentController
        val metadata = c?.metadata
        val state = c?.playbackState
        val playing = state?.state == PlaybackState.STATE_PLAYING

        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        var position = state?.position ?: 0L
        if (playing && state != null) {
            position += ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong()
        }
        if (duration > 0) position = position.coerceIn(0L, duration)

        if (::wakeBars.isInitialized) wakeBars.setPlaying(playing)
        nowPlaying.render(
            NowPlayingView.State(
                active = c != null,
                title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Unknown track",
                artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: c?.packageName.orEmpty(),
                source = c?.packageName?.let { appLabelFor(it) } ?: "",
                art = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART),
                playing = playing,
                positionMs = position,
                durationMs = duration
            )
        )
    }

    // =================================================
    // APP DRAWER
    // =================================================

    private inner class AppAdapter : BaseAdapter() {
        var items: List<AppEntry> = emptyList()
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val entry = items[position]
            val cell = (convertView as? LinearLayout) ?: LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(2), dp(8), dp(2), dp(4))
                addView(ImageView(this@MainActivity), LinearLayout.LayoutParams(dp(drawerIcon), dp(drawerIcon)))
                addView(TextView(this@MainActivity).apply {
                    textSize = 10f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                    typeface = Typeface.MONOSPACE
                    setPadding(0, dp(4), 0, 0)
                }, LinearLayout.LayoutParams(-1, -2))
            }
            (cell.getChildAt(0) as ImageView).apply {
                setImageDrawable(entry.icon)
                IconShape.apply(this, iconShape, cardBg, dp(drawerIcon))
            }
            (cell.getChildAt(1) as TextView).text = entry.label
            return cell
        }
    }

    private fun loadApps(onDone: (List<AppEntry>) -> Unit) {
        appCache?.let { onDone(it.filter { e -> !HideStore.isHidden(this, e.pkg) }); return }
        Thread {
            val pm = packageManager
            val list = pm.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
            ).filter { it.activityInfo.packageName != packageName }.map {
                AppEntry(
                    it.loadLabel(pm).toString(),
                    it.activityInfo.packageName,
                    ComponentName(it.activityInfo.packageName, it.activityInfo.name),
                    it.loadIcon(pm),
                    AppCategories.auto(it.activityInfo.packageName, it.activityInfo.applicationInfo)
                )
            }.sortedBy { it.label.lowercase() }
            appCache = list
            handler.post { onDone(list.filter { e -> !HideStore.isHidden(this@MainActivity, e.pkg) }) }
        }.start()
    }

    private fun createDrawer() {
        drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Design.of(prefs).shell, 24)
            setPadding(dp(12), dp(12), dp(12), dp(8))
            elevation = dp(30).toFloat()
            visibility = View.GONE
        }

        root.addView(drawer, FrameLayout.LayoutParams(-1, -1).apply {
            leftMargin = leftX()
            rightMargin = dp(10)
            topMargin = statusBarHeight() + dp(8)
            bottomMargin = dp(16)
        })

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "APPLICATIONS"
            textSize = 12f
            letterSpacing = 0.15f
            setTextColor(mint)
            typeface = Typeface.MONOSPACE
        }
        drawerCount = TextView(this).apply {
            textSize = 10.5f
            setTextColor(muted)
            typeface = Typeface.MONOSPACE
        }
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(drawerCount)
        header.addView(
            IconView(this, IconView.GEAR, muted).apply { setOnClickListener { showSettings() } },
            LinearLayout.LayoutParams(dp(30), dp(30)).apply { leftMargin = dp(6) }
        )
        drawer.addView(header)

        drawerSearch = EditText(this).apply {
            hint = "Search apps · todo: to add a task"
            setTextColor(Color.WHITE)
            setHintTextColor(muted)
            textSize = 13f
            typeface = Typeface.MONOSPACE
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            background = rounded(panel, 14)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        val catScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        AppCategories.names.forEach { name ->
            val chip = TextView(this).apply {
                text = name
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    drawerCat = name
                    refreshChips()
                    applyDrawerFilter()
                }
            }
            chip.tag = name
            catChips.add(chip)
            catRow.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(6) })
        }
        catScroll.addView(catRow)
        drawer.addView(catScroll, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        refreshChips()

        drawerAdapter = AppAdapter()
        val avail = screenW() - leftX() - dp(10) - dp(24)
        val cols = maxOf(3, avail / dp(drawerIcon + 28))

        drawerGrid = GridView(this).apply {
            numColumns = cols
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            verticalSpacing = dp(2)
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            selector = rounded(0x22FFFFFF, 12)
            adapter = drawerAdapter
            setOnItemClickListener { _, _, position, _ -> launchEntry(drawerAdapter.items[position]) }
            setOnItemLongClickListener { _, v, position, _ -> showAppMenu(drawerAdapter.items[position], v); true }
        }
        drawer.addView(drawerGrid, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(6) })
        // search now sits at the bottom, under the app grid
        drawer.addView(drawerSearch, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(8) })

        drawerSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { applyDrawerFilter() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        drawerSearch.setOnEditorActionListener { _, _, _ ->
            if (QuickCapture.tryCapture(drawerSearch.text.toString())) {
                drawerSearch.setText("")
                updateTodoCard()
                Toast.makeText(this, "Added to todo", Toast.LENGTH_SHORT).show()
            } else {
                drawerAdapter.items.firstOrNull()?.let { launchEntry(it) }
            }
            true
        }
    }

    private fun createNotifPopups() {
        notifPopups = NotificationPopups(
            this, root, statusBarHeight(),
            accent = { mint },
            iconFor = { appIconFor(it) },
            labelFor = { appLabelFor(it) },
            onOpen = { openNotification(it) }
        )
    }

    /** Only home-screen, non-DND, non-focus, real content notifications get a popup. */
    private fun shouldPop(sbn: StatusBarNotification): Boolean {
        if (!launcherVisible) return false
        val n = sbn.notification
        // 0x200 = Notification.FLAG_GROUP_SUMMARY, written out so it compiles on any SDK level
        if (sbn.packageName == packageName || (n.flags and 0x200) != 0) return false
        if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) return false
        if (n.category == Notification.CATEGORY_TRANSPORT ||
            n.category == Notification.CATEGORY_PROGRESS ||
            n.category == Notification.CATEGORY_SERVICE
        ) return false
        if (focus.active()) return false
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return false
        val ex = n.extras
        val title: String = ex?.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text: String = ex?.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        return title.isNotBlank() || text.isNotBlank()
    }

    private fun createTodoNudge() {
        todoNudge = TodoNudge(
            this, root, statusBarHeight(),
            onOpen = { showTasks() },
            canShow = {
                openPanels().isEmpty() && !tasksPanel.isOpen && !gamePanel.isOpen && !focus.active() &&
                    !(::notifPopups.isInitialized && notifPopups.isShowing())
            }
        )
    }

    private fun createTasksPanel() {
        tasksPanel = TasksPanel(this)
        tasksPanel.onChanged = { updateTodoCard() }
        root.addView(tasksPanel.view, FrameLayout.LayoutParams(-1, -1).apply {
            leftMargin = leftX()
            rightMargin = dp(10)
            topMargin = statusBarHeight() + dp(8)
            bottomMargin = dp(16)
        })
    }

    private fun createGamePanel() {
        gamePanel = GamePanel(this)
        gamePanel.onStartFocus = { if (!focus.active()) toggleFocus() }
        root.addView(gamePanel.view, FrameLayout.LayoutParams(-1, -1).apply {
            leftMargin = leftX()
            rightMargin = dp(10)
            topMargin = statusBarHeight() + dp(8)
            bottomMargin = dp(16)
        })
    }

    private fun showChoice() {
        if (personaChoice.isShowing()) {
            personaChoice.close()
            return
        }
        personaChoice.show(
            listOf(
                "Tasks" to { showTasks() },
                "Boo's room" to { showGame() }
            )
        )
    }

    private fun chooseWallpaper(video: Boolean = false) {
        val target = if (video) android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        else android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        startActivityForResult(Intent(Intent.ACTION_PICK, target), if (video) 4713 else 4712)
    }

    private fun onWallpaperPicked(resultCode: Int, data: Intent?, video: Boolean) {
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        fakeWall.importFrom(uri, video)
    }

    private fun showCalendar() {
        closeWidgets()
        hideControlCentre()
        hideQuick()
        hideAppDrawer()
        tasksPanel.hide()
        if (::gamePanel.isInitialized) gamePanel.hide()
        calendarPanel.show()
    }

    private fun showGame(tab: Int = -1) {
        closeWidgets()
        hideControlCentre()
        hideQuick()
        hideAppDrawer()
        tasksPanel.hide()
        gamePanel.openTab(tab)
    }

    private fun showTasks() {
        if (::gamePanel.isInitialized) gamePanel.hide()
        closeWidgets()
        hideControlCentre()
        hideQuick()
        hideAppDrawer()
        tasksPanel.show()
    }

    private fun refreshScreenTime() {
        if (!::screenLine.isInitialized) return
        if (!ScreenTime.hasAccess(this)) {
            screenLine.text = "Screen time: tap to grant usage access"
            screenLine.setOnClickListener {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
            return
        }
        screenLine.setOnClickListener(null)
        val s = ScreenTime.today(this)
        val top = s.top.joinToString(" · ") { "${appLabelFor(it.first)} ${fmtDur(it.second)}" }
        screenLine.text = "Screen ${fmtDur(s.totalMs)}" + if (top.isEmpty()) "" else "\n$top"
    }

    private fun fmtDur(ms: Long): String {
        val m = ms / 60000
        return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
    }

    private fun catOf(e: AppEntry): String = prefs.getString("cat_${e.pkg}", null) ?: e.autoCat

    private fun refreshChips() {
        catChips.forEach { c ->
            val on = c.tag == drawerCat
            c.background = rounded(if (on) mintDim else panel, 14)
            c.setTextColor(if (on) mint else muted)
        }
    }

    private fun pickCategory(e: AppEntry) {
        val names = AppCategories.assignable.toTypedArray()
        AlertDialog.Builder(this, DIALOG_THEME)
            .setTitle("Category for ${e.label}")
            .setSingleChoiceItems(names, names.indexOf(catOf(e))) { dlg, which ->
                prefs.edit().putString("cat_${e.pkg}", names[which]).apply()
                dlg.dismiss()
                applyDrawerFilter()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applyDrawerFilter() {
        if (!::drawerAdapter.isInitialized) return
        val q = drawerSearch.text.toString().trim()
        val all = (appCache ?: emptyList()).filter { !focus.isBlockedCat(catOf(it)) }
        val favs = favKeys()
        val base = if (q.isNotEmpty() || drawerCat == "All") all else all.filter { e ->
            if (drawerCat == "Favourites") favs.contains(e.component.flattenToString())
            else catOf(e) == drawerCat
        }
        val filtered = if (q.isEmpty()) base
        else base.filter { it.label.contains(q, true) }.sortedByDescending { it.label.startsWith(q, true) }
        drawerAdapter.items = filtered
        drawerAdapter.notifyDataSetChanged()
        drawerCount.text = "${filtered.size}" + if (focus.active()) " \u00b7 focus" else ""
    }

    private fun drawerOpen(): Boolean = ::drawer.isInitialized && drawer.visibility == View.VISIBLE

    private fun showAppDrawer() {
        if (drawerOpen()) { hideAppDrawer(); return }
        closeWidgets()
        hideControlCentre()
        hideQuick()
        tasksPanel.hide()
        if (::gamePanel.isInitialized) gamePanel.hide()

        drawerSearch.setText("")
        drawer.visibility = View.VISIBLE
        drawer.alpha = 0f
        drawer.translationY = dp(30).toFloat()
        drawer.animate().alpha(1f).translationY(0f).setDuration(200).start()
        loadApps { applyDrawerFilter() }
        applyDrawerFilter()
    }

    private fun hideAppDrawer() {
        if (!drawerOpen()) return
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(drawerSearch.windowToken, 0)
        drawer.animate().alpha(0f).translationY(dp(30).toFloat()).setDuration(160)
            .withEndAction { drawer.visibility = View.GONE; drawer.alpha = 1f; drawer.translationY = 0f }
            .start()
    }

    private fun launchComponent(cn: ComponentName) {
        val pkg = cn.packageName
        if (MindfulDelay.isMindful(prefs, pkg)) {
            MindfulDelay.show(this, prefs, appLabelFor(pkg), pkg) { launchNow(cn) }
            return
        }
        launchNow(cn)
    }

    private fun launchNow(cn: ComponentName) {
        closeAll()
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = cn
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        try { startActivity(intent) } catch (_: Exception) {}
    }

    private fun launchEntry(e: AppEntry) {
        hideAppDrawer()
        launchComponent(e.component)
    }

    private fun showAppMenu(e: AppEntry, v: View) {
        val key = e.component.flattenToString()
        val isFav = favKeys().contains(key)
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        showMenu(
            loc[0], loc[1] + v.height / 2,
            listOf<Pair<String, () -> Unit>>(
                (if (isFav) "Remove from favourites" else "Add to favourites") to { toggleFavourite(key) },
                "Move to category…" to { pickCategory(e) },
                (if (MindfulDelay.isMindful(prefs, e.pkg)) "Remove mindful pause" else "Mindful pause") to { MindfulDelay.toggle(prefs, e.pkg) },
                "App info" to { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${e.pkg}"))) },
                "Uninstall" to { startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${e.pkg}"))) }
            )
        )
    }

    // =================================================
    // POPUP MENUS
    // =================================================

    private fun menuAt(v: View, items: List<Pair<String, () -> Unit>>) {
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        showMenu(loc[0] + v.width + dp(8), loc[1], items)
    }

    /** Long-press menus: scrollable, centred on the right, styled with the current theme. */
    private fun showMenu(x0: Int, y0: Int, items: List<Pair<String, () -> Unit>>) {
        dismissPopups()
        val design = Design.of(prefs)
        val dm = resources.displayMetrics
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(12), dp(10), dp(12))
        }
        lateinit var menuWindow: PopupWindow
        items.forEachIndexed { i, (label, action) ->
            list.addView(
                TextView(this).apply {
                    text = label
                    textSize = 12.5f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    background = rounded(design.card2, design.radius)
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    setOnClickListener {
                        menuWindow.dismiss()
                        action()
                    }
                },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = if (i == 0) 0 else dp(6) }
            )
        }
        val scroll = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(list)
        }
        val h = (dm.heightPixels * 0.72f).toInt()
        menuWindow = PopupWindow(scroll, dp(260), h, true)
        menuWindow.setBackgroundDrawable(cardBackground(this, design))
        menuWindow.elevation = dp(16).toFloat()
        val x = dm.widthPixels - dp(260) - dp(16)
        val y = (dm.heightPixels - h) / 2
        menuWindow.showAtLocation(root, Gravity.TOP or Gravity.START, x, y)
        popup = menuWindow
    }

    private fun tickFocus() {
        val on = focus.active()
        if (::ghostCtl.isInitialized) ghostCtl.focusing = on
        if (on) dockRing.update(focus.fraction())
        if (focusWasOn && !on) finishFocus(true)
        focusWasOn = on
    }

    private fun toggleFocus() {
        if (focus.active()) finishFocus(false) else showFocusDialog(this, focus) { m -> startFocus(m) }
    }

    private fun startFocus(minutes: Int) {
        focus.start(minutes)
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.isNotificationPolicyAccessGranted) {
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            prefs.edit().putBoolean("focus_dnd", true).apply()
        } else {
            Toast.makeText(this, "Allow Do Not Disturb access to also silence notifications", Toast.LENGTH_LONG).show()
        }
        focusWasOn = true
        dndShown = null
        hideQuick()
        refreshQuickTiles()
        if (drawerOpen()) applyDrawerFilter()
    }

    private fun finishFocus(completed: Boolean) {
        focus.stop()
        focusWasOn = false
        if (prefs.getBoolean("focus_dnd", false)) {
            prefs.edit().putBoolean("focus_dnd", false).apply()
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.isNotificationPolicyAccessGranted) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            }
        }
        dndShown = null
        dockRing.update(batteryFrac)
        if (completed && ::ghostCtl.isInitialized) ghostCtl.celebrate()
        if (completed) Game.onFocusDone(this, (prefs.getLong("focus_total", 0L) / 60000L).toInt())
        if (drawerOpen()) applyDrawerFilter()
        refreshQuickTiles()
    }

    private fun showSettings() {
        showLauncherSettings(this, prefs) { recreate() }
    }

    private fun showContextMenu() {
        showMenu(
            lastTouchX.toInt(), lastTouchY.toInt(),
            listOf<Pair<String, () -> Unit>>(
                "Applications" to { showAppDrawer() },
                "Shortcuts" to { toggleQuick() },
                "Favourite apps" to { showFavouritesPicker() },
                "Launcher settings" to { showSettings() },
                "Dashboard" to { toggleDashboard() },
                "Tasks" to { showTasks() },
                "Boo's cabin" to { showGame(2) },
                "Quests & stats" to { showGame(0) },
                "Brain dump" to { Game.brainDump(this) },
                "Widgets" to { toggleWidgets() },
                "Notification Center" to { toggleControlCentre() },
                "Do Not Disturb" to { toggleDnd() },
                "Wallpaper" to { startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper")) },
                "Wallpaper: add photo" to { chooseWallpaper(false) },
                "Wallpaper: add video" to { chooseWallpaper(true) },
                "Wallpaper: library (view and crop)" to { wallLibrary.show() },
                "Wallpaper: auto-change (${if (fakeWall.autoOn()) "on" else "off"})" to { fakeWall.toggleAuto() },
                "Wallpaper: change every…" to { fakeWall.chooseInterval() },
                "Wallpaper: theme for this wallpaper" to { fakeWall.pickThemeForActive() },
                "Wallpaper: change transition style" to {
                    android.widget.Toast.makeText(this, "Transition: " + fakeWall.cycleStyle(), android.widget.Toast.LENGTH_SHORT).show()
                },
                "Wallpaper: next" to { fakeWall.next() },
                "Wallpaper: previous" to { fakeWall.prev() },
                "Wallpaper: remove current" to { fakeWall.removeCurrent() },
                "Hidden apps (vault)" to { Vault.gate(this) { Vault.manage(this) { rebuildFavourites() } } },
                "Music app for now-playing" to { chooseMusicApp() },
                "Check-ins: ${if (CheckIns.isOn(this)) "on" else "off"}" to { CheckIns.toggle(this) },
                "Check-in every…" to { CheckIns.chooseEvery(this) { CheckIns.refreshToday(this) } },
                "Design: ${Design.of(prefs).name}" to { showDesignPicker(this, prefs) { recreate() } },
                "Settings" to { startActivity(Intent(Settings.ACTION_SETTINGS)) }
            )
        )
    }

    // =================================================
    // WIDGETS PANEL & PICKER
    // =================================================

    private lateinit var widgetsCanvas: FrameLayout

    private fun createWidgetsPanel() {
        widgetsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(ncBg, 24)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            elevation = dp(28).toFloat()
            visibility = View.GONE
        }
        val w = minOf(screenW() - leftX() - dp(8), dp(440))
        root.addView(
            widgetsPanel,
            FrameLayout.LayoutParams(w, -1, Gravity.START).apply {
                leftMargin = leftX()
                topMargin = statusBarHeight() + dp(8)
                bottomMargin = dp(16)
            }
        )

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            TextView(this).apply {
                text = "Widgets"
                textSize = 14f
                setTextColor(Color.WHITE)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        header.addView(TextView(this).apply {
            text = "+"
            textSize = 24f
            typeface = Typeface.MONOSPACE
            setTextColor(mint)
            setPadding(dp(8), 0, dp(12), 0)
            setOnClickListener { showWidgetPicker() }
        })
        header.addView(TextView(this).apply {
            text = "✕"
            textSize = 17f
            setTextColor(muted)
            setOnClickListener { closeWidgets() }
        })
        widgetsPanel.addView(header)

        // free-form canvas: drag by the top bar, resize with the corner grip
        widgetsCanvas = FrameLayout(this).apply {
            background = rounded(cardBg, 16)
            clipChildren = true
            clipToOutline = true
        }
        widgetsPanel.addView(widgetsCanvas, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })

        widgetIds.clear()
        prefs.getString("widgets", "")!!.split(",").mapNotNull { it.toIntOrNull() }.forEach { widgetIds.add(it) }
        loadWidgets()
    }

    private fun saveWidgets() {
        prefs.edit().putString("widgets", widgetIds.joinToString(",")).apply()
    }

    private fun toggleWidgets() {
        if (widgetsPanel.visibility == View.VISIBLE) {
            closeWidgets()
            return
        }
        dismissPopups()
        if (drawerOpen()) hideAppDrawer()
        hideControlCentre()
        hideQuick()
        showPanel(widgetsPanel)
    }

    private fun closeWidgets() {
        if (!::widgetsPanel.isInitialized) return
        if (widgetsPanel.visibility == View.VISIBLE) hidePanel(widgetsPanel)
    }

    private fun loadWidgets() {
        widgetsCanvas.removeAllViews()
        val valid = widgetIds.filter { widgetManager.getAppWidgetInfo(it) != null }
        if (valid.size != widgetIds.size) {
            widgetIds.clear()
            widgetIds.addAll(valid)
            saveWidgets()
        }

        if (widgetIds.isEmpty()) {
            widgetsCanvas.addView(
                TextView(this).apply {
                    text = "No widgets yet.\nTap + to add one,\nthen drag and resize it."
                    textSize = 12f
                    typeface = Typeface.MONOSPACE
                    gravity = Gravity.CENTER
                    setTextColor(muted)
                },
                FrameLayout.LayoutParams(-1, -1)
            )
            return
        }

        widgetIds.forEach { id -> addWidgetView(id, widgetManager.getAppWidgetInfo(id)) }
    }

    /** Saved geometry in dp -> px: x, y, w, h. */
    private fun geoOf(id: Int, info: AppWidgetProviderInfo): IntArray {
        val saved = prefs.getString("wg_$id", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
        if (saved != null && saved.size == 4) {
            return intArrayOf(dp(saved[0]), dp(saved[1]), dp(saved[2]), dp(saved[3]))
        }
        val n = widgetIds.indexOf(id).coerceAtLeast(0) % 6
        return intArrayOf(
            dp(8 + n * 14), dp(8 + n * 14),
            maxOf(info.minWidth, dp(130)), maxOf(info.minHeight, dp(90))
        )
    }

    private fun saveGeo(id: Int, x: Int, y: Int, w: Int, h: Int) {
        val d = resources.displayMetrics.density
        prefs.edit().putString(
            "wg_$id",
            "${(x / d).toInt()},${(y / d).toInt()},${(w / d).toInt()},${(h / d).toInt()}"
        ).apply()
    }

    private fun notifySize(host: AppWidgetHostView, w: Int, h: Int) {
        val d = resources.displayMetrics.density
        val wd = (w / d).toInt()
        val hd = (h / d).toInt()
        host.updateAppWidgetSize(Bundle(), wd, hd, wd, hd)
    }

    private fun addWidgetView(id: Int, info: AppWidgetProviderInfo) {
        val g = geoOf(id, info)
        if (prefs.getString("wg_$id", null) == null) saveGeo(id, g[0], g[1], g[2], g[3])

        val hostView = widgetHost.createView(this, id, info)
        val frame = FrameLayout(this).apply {
            background = rounded(ncCard, 14)
            clipToOutline = true
        }
        frame.addView(hostView, FrameLayout.LayoutParams(-1, -1))

        // top bar: drag handle + remove
        val handle = FrameLayout(this).apply { setBackgroundColor(0x88000000.toInt()) }
        handle.addView(
            IconView(this, IconView.LIST, Color.rgb(200, 210, 220)),
            FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
        )
        handle.addView(
            TextView(this).apply {
                text = "✕"
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setOnClickListener { removeWidget(id) }
            },
            FrameLayout.LayoutParams(dp(28), -1, Gravity.END)
        )
        frame.addView(handle, FrameLayout.LayoutParams(-1, dp(22), Gravity.TOP))

        // bottom-right resize grip
        val grip = IconView(this, IconView.GRIP, Color.rgb(200, 210, 220)).apply {
            background = rounded(0x88000000.toInt(), 8)
        }
        frame.addView(grip, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.BOTTOM or Gravity.END))

        attachDrag(handle, frame, id)
        attachResize(grip, frame, hostView, id)

        widgetsCanvas.addView(
            frame,
            FrameLayout.LayoutParams(g[2], g[3]).apply {
                leftMargin = g[0]
                topMargin = g[1]
            }
        )
        notifySize(hostView, g[2], g[3])
    }

    private fun attachDrag(handle: View, frame: View, id: Int) {
        var sx = 0f
        var sy = 0f
        var ox = 0
        var oy = 0
        handle.setOnTouchListener { _, e ->
            val lp = frame.layoutParams as FrameLayout.LayoutParams
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY
                    ox = lp.leftMargin; oy = lp.topMargin
                    frame.bringToFront()
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.leftMargin = (ox + (e.rawX - sx)).toInt()
                        .coerceIn(0, maxOf(0, widgetsCanvas.width - lp.width))
                    lp.topMargin = (oy + (e.rawY - sy)).toInt()
                        .coerceIn(0, maxOf(0, widgetsCanvas.height - lp.height))
                    frame.layoutParams = lp
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    saveGeo(id, lp.leftMargin, lp.topMargin, lp.width, lp.height)
            }
            true
        }
    }

    private fun attachResize(grip: View, frame: View, host: AppWidgetHostView, id: Int) {
        var sx = 0f
        var sy = 0f
        var ow = 0
        var oh = 0
        val minSize = dp(70)
        grip.setOnTouchListener { _, e ->
            val lp = frame.layoutParams as FrameLayout.LayoutParams
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX; sy = e.rawY
                    ow = lp.width; oh = lp.height
                    frame.bringToFront()
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.width = (ow + (e.rawX - sx)).toInt()
                        .coerceIn(minSize, maxOf(minSize, widgetsCanvas.width - lp.leftMargin))
                    lp.height = (oh + (e.rawY - sy)).toInt()
                        .coerceIn(minSize, maxOf(minSize, widgetsCanvas.height - lp.topMargin))
                    frame.layoutParams = lp
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    notifySize(host, lp.width, lp.height)
                    saveGeo(id, lp.leftMargin, lp.topMargin, lp.width, lp.height)
                }
            }
            true
        }
    }

    private fun removeWidget(id: Int) {
        widgetHost.deleteAppWidgetId(id)
        widgetIds.remove(id)
        prefs.edit().remove("wg_$id").apply()
        saveWidgets()
        loadWidgets()
    }

    private fun showWidgetPicker() {
        dismissPopups()
        popup = openWidgetPicker(this, root, widgetManager, mint) { startAddWidget(it) }
    }

    private fun startAddWidget(info: AppWidgetProviderInfo) {
        val id = widgetHost.allocateAppWidgetId()
        pendingWidgetId = id

        if (widgetManager.bindAppWidgetIdIfAllowed(id, info.provider)) {
            configureOrFinish(id)
        } else {
            @Suppress("DEPRECATION")
            startActivityForResult(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                },
                REQ_BIND
            )
        }
    }

    private fun configureOrFinish(id: Int) {
        val info = widgetManager.getAppWidgetInfo(id)
        if (info?.configure != null) {
            pendingWidgetId = id
            widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIGURE, null)
        } else {
            finishAddWidget(id)
        }
    }

    private fun finishAddWidget(id: Int) {
        widgetIds.add(id)
        saveWidgets()
        loadWidgets()
        if (widgetsPanel.visibility != View.VISIBLE) toggleWidgets()
    }

    // =================================================
    // LIFECYCLE
    // =================================================

    override fun onResume() {
        super.onResume()
        launcherVisible = true
        rebuildFavourites()
        if (::fakeWall.isInitialized) fakeWall.resume()
        updateTodoCard()
        if (::eventWidget.isInitialized) eventWidget.refresh()
        handler.removeCallbacks(updateRunnable)
        handler.post(updateRunnable)
        rebuildFavourites()
    }

    override fun onPause() {
        launcherVisible = false
        if (::fakeWall.isInitialized) fakeWall.pause()
        if (::notifPopups.isInitialized) notifPopups.clear()
        if (::tasksPanel.isInitialized) tasksPanel.hide()
        if (::gamePanel.isInitialized) gamePanel.hide()
        handler.removeCallbacks(updateRunnable)
        closeAllNow() // leaving the screen / screen off / opening an app
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        try { widgetHost.startListening() } catch (_: Exception) {}
    }

    override fun onStop() {
        try { widgetHost.stopListening() } catch (_: Exception) {}
        super.onStop()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        closeAll()
        if (intent?.getBooleanExtra("open_tasks", false) == true) showTasks()
    }

    private var popup: PopupWindow? = null
    private var swallowTouch = false

    private fun dismissPopups() {
        try { popup?.dismiss() } catch (_: Exception) {}
        popup = null
    }

    private fun openPanels(): List<View> {
        val l = mutableListOf<View>()
        if (::controlCentre.isInitialized && controlCentre.visibility == View.VISIBLE) l.add(controlCentre)
        if (::quickPanel.isInitialized && quickPanel.visibility == View.VISIBLE) l.add(quickPanel)
        if (::widgetsPanel.isInitialized && widgetsPanel.visibility == View.VISIBLE) l.add(widgetsPanel)
        if (::drawer.isInitialized && drawer.visibility == View.VISIBLE) l.add(drawer)
        return l
    }

    private fun hit(v: View, x: Int, y: Int): Boolean {
        if (v.visibility != View.VISIBLE) return false
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return x >= loc[0] && x < loc[0] + v.width && y >= loc[1] && y < loc[1] + v.height
    }

    private fun killPanel(v: View) {
        v.animate().cancel()
        v.visibility = View.GONE
        v.alpha = 1f
        v.scaleX = 1f
        v.scaleY = 1f
        v.translationY = 0f
    }

    /** Instant close, no animation (used when the screen goes away). */
    private fun closeAllNow() {
        dismissPopups()
        if (::controlCentre.isInitialized) killPanel(controlCentre)
        if (::quickPanel.isInitialized) killPanel(quickPanel)
        if (::widgetsPanel.isInitialized) killPanel(widgetsPanel)
        if (::drawer.isInitialized) {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(drawerSearch.windowToken, 0)
            killPanel(drawer)
        }
    }

    /** Tapping anywhere outside an open panel (and the dock) closes it. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::quickOpen.isInitialized && openPanels().isEmpty()) quickOpen.feed(ev)
        if (swallowTouch) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                swallowTouch = false
            }
            return true
        }
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            val open = openPanels()
            if (open.isNotEmpty()) {
                val x = ev.rawX.toInt()
                val y = ev.rawY.toInt()
                if (!hit(dock, x, y) && open.none { hit(it, x, y) }) {
                    swallowTouch = true
                    closeAll()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun closeAll() {
        if (::gamePanel.isInitialized) gamePanel.hide()
        if (drawerOpen()) hideAppDrawer()
        closeWidgets()
        hideControlCentre()
        hideQuick()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        closeAll()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_BIND -> if (resultCode == RESULT_OK) configureOrFinish(pendingWidgetId) else widgetHost.deleteAppWidgetId(pendingWidgetId)
            REQ_CONFIGURE -> if (resultCode == RESULT_OK) finishAddWidget(pendingWidgetId) else widgetHost.deleteAppWidgetId(pendingWidgetId)
            4712 -> onWallpaperPicked(resultCode, data, false)
            4713 -> onWallpaperPicked(resultCode, data, true)
            4714 -> {
                val id = pendingFolderId
                val uri = data?.data
                if (resultCode == RESULT_OK && id != null && uri != null) {
                    FolderStore.all(prefs).firstOrNull { it.id == id }?.let { f ->
                        FolderStore.copyIcon(this, uri, id)?.let { path ->
                            f.icon = path
                            FolderStore.put(prefs, f)
                            rebuildFavourites()
                        }
                    }
                }
                pendingFolderId = null
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(updateRunnable)
        try { unregisterReceiver(notificationReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(packageReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(unlockReceiver) } catch (_: Exception) {}
        try { (getSystemService(CAMERA_SERVICE) as CameraManager).unregisterTorchCallback(torchCb) } catch (_: Exception) {}
        super.onDestroy()
    }
}

// =====================================================
// CUSTOM VIEWS
// =====================================================
