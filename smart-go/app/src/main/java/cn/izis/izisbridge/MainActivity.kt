package cn.izis.izisbridge

import android.content.*
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.IBinder
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private var setupDialog: AlertDialog? = null
    private var setupServer: PhoneSetupServer? = null
    internal var service: TrainingService? = null
        private set
    private var visible = false
    private var bound = false
    private var matchSettings = false
    internal var page = "Home"
        private set
    private val playerPanels = mutableListOf<LinearLayout>()
    private val moveButtons = mutableListOf<Button>()
    private val analysisTabs = mutableMapOf<String, Button>()
    private var analysisBar: LinearLayout? = null
    private var analysisTitle: TextView? = null
    private var winrateLabel: TextView? = null
    private var winrateGraph: WinrateGraph? = null
    private var undoFromAnalysis: Button? = null
    private var retryAnalysis: Button? = null
    private var resultButton: Button? = null
    private var analysisPoint: Int? = null
    internal lateinit var body: LinearLayout
    private var statusView: TextView? = null
    private val connectionSummaries = mutableListOf<Pair<TextView, ProfileStatus>>()
    private var detailsView: TextView? = null
    private var teachingAlert: TextView? = null
    private var keepMove: Button? = null
    private var boardView: GoBoardView? = null
    private var exportId: String? = null
    private var stagingExport = false
    internal val studyUi by lazy { StudyUi(this) }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = (binder as TrainingService.LocalBinder).service
            service!!.recoverComputer = {
                val current = service
                val record = current?.desktop?.optJSONObject("record")
                if (visible && current != null && record != null) withComputer(current) {
                    if (current.gameInProgress && current.desktop?.optString("game_id") == record.optString("id"))
                        current.resumeSaved(JSONObject(record.toString()).put("profile", "desktop")) { ok ->
                            if (!ok) showNotice(current)
                        }
                }
            }
            service!!.changed = { refresh() }; service!!.visibility(visible)
            if (page == "Home" && service!!.gameInProgress) page = "Match"
            else if (page in setOf("Match", "Result") && !service!!.gameInProgress && !service!!.finishedGame) page = "Home"
            build()
        }
        override fun onServiceDisconnected(name: ComponentName) { service = null; build() }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        if (getSharedPreferences("ui", MODE_PRIVATE).getBoolean("lightMode", false)) setTheme(R.style.Theme_IZISBridge_Light)
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleBack()
        })
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        matchSettings = savedInstanceState?.getBoolean("matchSettings") == true
        page = savedInstanceState?.getString("page")?.takeUnless { it in setOf("Game details", "Review") } ?: "Home"
        exportId = savedInstanceState?.getString("exportId")?.takeIf { it.matches(Regex("[0-9a-f-]{36}")) }
        studyUi.restoreImport(savedInstanceState)
        val intent = Intent(this, TrainingService::class.java)
        ContextCompat.startForegroundService(this, intent)
        bound = bindService(intent, connection, Context.BIND_AUTO_CREATE)
        build()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); outState.putString("page", page); outState.putString("exportId", exportId)
        outState.putBoolean("matchSettings", matchSettings)
        studyUi.saveImport(outState)
    }
    internal lateinit var dock: LinearLayout
    internal fun dp(v: Int) = (resources.displayMetrics.density * v).toInt()
    internal fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(8)) }
    internal fun text(value: String, parent: LinearLayout = body): TextView = TextView(this).apply {
        text = value; textSize = 16f; setTextColor(palette.text); setPadding(0, dp(6), 0, dp(6)); parent.addView(this)
    }
    internal fun button(label: String, parent: LinearLayout = body, action: () -> Unit) = Button(this).apply {
        text = label; style(this); setOnClickListener { safe(action) }
        parent.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
    }
    internal fun safe(action: () -> Unit) {
        try { action() } catch (e: Exception) {
            AlertDialog.Builder(this).setTitle(R.string.app_name).setMessage(e.message?.take(240) ?: getString(R.string.action_unavailable)).setPositiveButton(getString(R.string.ok), null).show()
        }
    }
    internal val uiPrefs get() = getSharedPreferences("ui", MODE_PRIVATE)
    internal val palette by lazy { SmartPalette(!uiPrefs.getBoolean("lightMode", false)) }
    internal fun go(pageName: String) {
        if (pageName == "Settings" || pageName == "Connections" && page in listOf("Match", "Home"))
            matchSettings = page == "Match"
        page = pageName
        build()
    }
    private fun qrBitmap(url: String): Bitmap {
        val matrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 400, 400)
        val pixels = IntArray(400 * 400) { if (matrix[it % 400, it / 400]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(pixels, 400, 400, Bitmap.Config.ARGB_8888)
    }

    internal fun websiteOnPhone(title: String, url: String) {
        val content = column()
        text(getString(R.string.scan_with_your_phone_to_open_this), content)
        content.addView(ImageView(this).apply {
            setImageBitmap(qrBitmap(url))
            contentDescription = getString(R.string.qr_code_for, title)
        }, LinearLayout.LayoutParams(-1, dp(230)))
        text(url, content).setTextIsSelectable(true)
        AlertDialog.Builder(this).setTitle(title).setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton(getString(R.string.close), null).show()
    }

    private fun parentPage() = when (page) {
        "Configure connections", "Connection details" -> "Connections"
        "Settings", "Connections" -> if (matchSettings && service?.gameInProgress == true) "Match" else "Home"
        "Analysis", "Result" -> "Match"
        "Game details", "Library sources", "Historical Sources" -> "Library"
        "Review" -> if (studyUi.review?.entry?.source == LibrarySource.JOSEKIPEDIA) "Study" else "Game details"
        else -> "Home"
    }

    private fun shape(fill: Int, edge: Int = fill, radius: Int = 8) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(fill)
        if (edge != fill) setStroke(dp(1).coerceAtLeast(1), edge)
    }

    internal fun cardBackground() = RippleDrawable(ColorStateList.valueOf(0x2877938c), shape(palette.surface, palette.border), null)

    private fun style(control: Button, selected: Boolean = false, primary: Boolean = false, dangerous: Boolean = false) {
        val fill = when { primary -> palette.jade; selected -> palette.jadeSurface; dangerous -> palette.dangerSurface; else -> palette.surface }
        val ink = when { primary -> palette.onJade; selected -> palette.jade; dangerous -> palette.danger; else -> palette.text }
        val edge = when { primary -> fill; selected -> palette.jade; dangerous -> palette.danger; else -> palette.border }
        control.setTextColor(ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()), intArrayOf(palette.muted, ink)))
        control.backgroundTintList = null
        control.background = RippleDrawable(ColorStateList.valueOf(0x2877938c), shape(fill, edge), null)
        control.isAllCaps = false
        control.isSelected = selected
        control.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        control.minimumHeight = dp(48)
        control.minHeight = dp(48)
        control.minimumWidth = 0
        control.minWidth = 0
        control.setPadding(dp(4), 0, dp(4), 0)
    }

    internal fun space(parent: LinearLayout, height: Int) = parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))

    internal fun row(parent: LinearLayout = body) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        parent.addView(this, LinearLayout.LayoutParams(-1, -2))
    }

    internal fun rowButton(row: LinearLayout, name: String, weight: Float = 1f, size: Float = 14f,
        selected: Boolean = false, dangerous: Boolean = false, click: () -> Unit): Button = Button(this).apply {
        text = name
        textSize = size
        style(this, selected = selected, dangerous = dangerous)
        row.addView(this, LinearLayout.LayoutParams(0, dp(50), weight).apply {
            if (row.childCount > 0) marginStart = dp(6)
        })
        setOnClickListener { safe(click) }
    }

    internal fun menuButton(bar: LinearLayout, description: String, click: (View) -> Unit): Button {
        val more = Button(this).apply {
            text = "⋮"; textSize = 22f; contentDescription = description; style(this)
            setOnClickListener(click)
        }
        bar.addView(more, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(4) })
        return more
    }

    internal fun toolbarButton(bar: LinearLayout, label: String, width: Int = 104, selected: Boolean = false,
                               action: () -> Unit): Button {
        val button = Button(this).apply {
            text = label; textSize = 13f; style(this, selected = selected)
            setOnClickListener { safe(action) }
        }
        bar.addView(button, LinearLayout.LayoutParams(dp(width), dp(48)))
        return button
    }

    private fun title(parent: LinearLayout, value: String, back: (() -> Unit)? = null): LinearLayout {
        val bar = row(parent)
        if (back != null) {
            val arrow = Button(this).apply {
                text = "‹"; textSize = 26f; contentDescription = getString(R.string.back); style(this)
                setOnClickListener { back() }
            }
            bar.addView(arrow, LinearLayout.LayoutParams(dp(48), dp(48)))
        }
        val label = TextView(this).apply {
            text = value; textSize = 25f; setTextColor(palette.text); setTypeface(Typeface.SERIF, Typeface.NORMAL)
            setPadding(if (back == null) 0 else dp(9), 0, 0, 0)
        }
        bar.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
        return bar
    }

    private fun build() {
        studyUi.retireSearch()
        val root = column().apply { setBackgroundColor(palette.background) }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(dp(14) + bars.left, dp(6) + bars.top, dp(14) + bars.right, dp(8) + bars.bottom)
            insets
        }
        statusView = null; detailsView = null; teachingAlert = null; keepMove = null; boardView = null
        resultButton = null; moveButtons.clear(); playerPanels.clear(); analysisTabs.clear(); analysisBar = null
        analysisTitle = null; winrateGraph = null; winrateLabel = null; undoFromAnalysis = null; retryAnalysis = null
        connectionSummaries.clear()
        val s = service
        s?.analysisScreen(page == "Analysis")
        val heading = when (page) { "Home" -> ""; "Result" -> getString(R.string.game_result); "Review" -> studyUi.screenTitle; else -> getString(when (page) {
            "Match" -> R.string.match
            "Settings" -> R.string.settings
            "Connections" -> R.string.connections
            "Configure connections" -> R.string.configure_connections
            "Connection details" -> R.string.connection_details
            "Study" -> R.string.study
            "Library" -> R.string.library
            "Games" -> R.string.games
            "Game details" -> R.string.game_details
            "Library sources" -> R.string.library_sources
            "Historical Sources" -> R.string.historical_sources
            else -> R.string.analysis_detail
        }) }
        if (heading.isNotEmpty()) {
            val bar = title(root, heading, if (page == "Match") null else {
                { backPage() }
            })
            if (page == "Library" || page == "Games") studyUi.layoutSelector(bar)
            if (page == "Review" && s != null) studyUi.addMenu(bar, s)
            if (page == "Match" && s != null) {
                toolbarButton(bar, getString(R.string.analysis), selected = true) {
                    go("Analysis")
                    if (s.visualization == null && !s.showWinrate) s.selectVisualization(BoardAnalysis.BEST)
                }
                val more = Button(this).apply {
                    text = "⋮"; textSize = 22f; contentDescription = getString(R.string.game_menu); style(this)
                    setOnClickListener { view ->
                        PopupMenu(this@MainActivity, view).apply {
                            fun add(id: Int) { menu.add(0, id, 0, id) }
                            listOf(R.string.home, R.string.new_game, R.string.library, R.string.study,
                                R.string.settings, R.string.connections).forEach(::add)
                            if (screenPosition(s) != null) add(if (s.gameInProgress) R.string.save_and_leave else R.string.close_game)
                            if (canChangeSpeed(s))
                                add(R.string.ai_playing_speed)
                            if (!s.automaticMoves) add(R.string.confirm_move)
                            if (!s.finishedGame && !s.review && screenPosition(s)?.rules == GameRules.JAPANESE) {
                                add(R.string.agree_no_result)
                            }
                            if (s.storageError) add(R.string.retry_save)
                            setOnMenuItemClickListener { item ->
                                safe {
                                    when (item.itemId) {
                                        R.string.new_game -> newGame(s)
                                        R.string.save_and_leave, R.string.close_game -> s.closeGame { go("Home") }
                                        R.string.ai_playing_speed -> changeSpeed(s)
                                        R.string.confirm_move -> s.confirmPhysicalMove()
                                        R.string.retry_save -> s.retrySave()
                                        R.string.agree_no_result -> AlertDialog.Builder(this@MainActivity)
                                            .setTitle(getString(R.string.record_no_result))
                                            .setMessage(getString(R.string.use_this_when_both_sides_agree_the))
                                            .setNegativeButton(getString(R.string.keep_playing), null)
                                            .setPositiveButton(getString(R.string.record_no_result_detail)) { _, _ ->
                                                safe { s.action("finish", "Void") { ok -> if (ok) go("Result") else showNotice(s) } }
                                            }.show()
                                        R.string.library -> go("Library")
                                        R.string.study -> go("Study")
                                        R.string.settings -> go("Settings")
                                        R.string.connections -> go("Connections")
                                        R.string.home -> go("Home")
                                    }
                                }
                                true
                            }
                            show()
                        }
                    }
                }
                bar.addView(more, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(4) })
            }
        }
        body = column().apply { setPadding(0, dp(6), 0, dp(6)) }
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        dock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(dock, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
        if (s == null) { text(getString(R.string.opening_izis_open_go)); return }
        when (page) {
            "Home" -> home(s)
            "Settings" -> settings(s)
            "Connections" -> connections(s)
            "Configure connections" -> configureConnections(s)
            "Connection details" -> connectionDetails(s)
            "Library", "Games", "Game details", "Library sources", "Historical Sources", "Study", "Review" -> studyUi.render(s)
            "Result" -> result(s)
            else -> match(s)
        }
        refresh()
    }

    private fun home(s: TrainingService) {
        space(body, 20)
        val masthead = row()
        val name = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        masthead.addView(name, LinearLayout.LayoutParams(0, -2, 1f))
        text(getString(R.string.app_name), name).apply {
            typeface = Typeface.SERIF
            textSize = 31f
        }
        text(getString(R.string.play_learn_analyze), name).textSize = 15f
        masthead.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(72), dp(72)))
        space(body, 24)
        text(getString(R.string.play)).apply { textSize = 23f; typeface = Typeface.SERIF }
        button(getString(R.string.new_game)) { newGame(s) }.apply { style(this, primary = true); minHeight = dp(58); textSize = 19f }
        button(getString(R.string.unfinished_games)) { studyUi.openCollection("Unfinished") }
        s.latestUnfinished()?.let { record ->
            space(body, 10)
            val settings = record.optJSONObject("smartgo")
            val size = record.optInt("size", 19)
            val opponent = when {
                settings?.optString("program") == "katrain" -> settings.opponentName(this)
                record.optString("profile") == "desktop" -> getString(R.string.local_computer)
                record.optString("provider") == "kifubara" -> "Kifubara"
                else -> "Read19"
            }
            button(getString(R.string.continue_game, size, size, opponent.trim())) {
                continueGame(s, record)
            }.apply { minHeight = dp(64); gravity = Gravity.CENTER_VERTICAL or Gravity.START; setPadding(dp(16), 0, dp(10), 0) }
        }
        space(body, 16)
        text(getString(R.string.library)).apply { textSize = 23f; typeface = Typeface.SERIF }
        row().also {
            for (name in listOf("My Games", "Historical", "Favorites"))
                rowButton(it, studyUi.collectionTitle(name)) { studyUi.openCollection(name) }
        }
        space(body, 16)
        text(getString(R.string.study)).apply { textSize = 23f; typeface = Typeface.SERIF }
        button("Josekipedia") { go("Study") }
        space(body, 24)
        row().also {
            rowButton(it, getString(R.string.settings)) { go("Settings") }
            rowButton(it, getString(R.string.connections)) { go("Connections") }
        }
    }

    internal fun showNotice(s: TrainingService) {
        Toast.makeText(this, s.notice.ifBlank { getString(R.string.action_unavailable) }, Toast.LENGTH_LONG).show()
    }
    private fun canChangeSpeed(s: TrainingService) = !s.remoteGame && s.gameInProgress &&
        s.desktop?.optJSONObject("capabilities")?.optBoolean("opponent_speed") == true

    private fun changeSpeed(s: TrainingService) {
        chooseOpponentSpeed(s.desktop?.optString("opponent_speed")) { speed ->
            s.setOpponentSpeed(speed) { ok ->
                if (!ok) showNotice(s)
                else if (page == "Settings" && matchSettings && !isDestroyed) go("Match")
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::body.isInitialized) {
            service?.updateNotification()
            build()
        }
    }

    private fun settings(s: TrainingService) {
        val locales = listOf("", "en", "zh-Hans")
        val labels = arrayOf(getString(R.string.system_default), getString(R.string.english), getString(R.string.chinese_simplified))
        val current = locales.indexOf(AppCompatDelegate.getApplicationLocales().toLanguageTags()).coerceAtLeast(0)
        button(getString(R.string.language) + " · " + labels[current]) {
            AlertDialog.Builder(this).setTitle(R.string.language)
                .setSingleChoiceItems(labels, current) { dialog, index ->
                    dialog.dismiss()
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(locales[index]))
                }.show()
        }
        if (matchSettings && canChangeSpeed(s)) button(getString(R.string.ai_playing_speed)) { changeSpeed(s) }
        text(getString(R.string.appearance))
        row().also {
            val light = uiPrefs.getBoolean("lightMode", false)
            for ((label, value) in listOf(getString(R.string.light) to true, getString(R.string.dark) to false)) {
                rowButton(it, label, selected = light == value) {
                    if (light != value) { uiPrefs.edit().putBoolean("lightMode", value).apply(); recreate() }
                }
            }
        }
        button(getString(R.string.connections)) { go("Connections") }
        row().also {
            rowButton(it, getString(R.string.library)) { go("Library") }
            rowButton(it, getString(R.string.study)) { go("Study") }
        }
        button(getString(R.string.physical_board_help)) { help() }
        body.addView(CheckBox(this).apply { text = getString(R.string.submit_stable_human_moves_automatically); isChecked = s.automaticMoves; setOnCheckedChangeListener { _, value -> s.setAutomaticMoves(value) } })
        if (!s.automaticMoves) button(getString(R.string.confirm_physical_move)) { s.confirmPhysicalMove() }
        if (s.storageError) button(getString(R.string.retry_save)) { s.retrySave() }
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        text(getString(R.string.analysis_behavior))
        val behavior = spinner(listOf(getString(R.string.on_demand), getString(R.string.after_each_move)), body)
        behavior.setSelection(if (s.afterEach) 1 else 0)
        text(getString(R.string.analysis_depth))
        val depth = spinner(listOf(getString(R.string.fast_visits), getString(R.string.balanced_visits), getString(R.string.deep_visits)), body)
        depth.setSelection(s.depth)
        onSelection(behavior) { s.setAnalysisOptions(depth.selectedItemPosition, it == 1) }
        onSelection(depth) { s.setAnalysisOptions(it, behavior.selectedItemPosition == 1) }
        text(getString(R.string.higher_visits_and_after_each_move_analysis))
        text(getString(R.string.led_brightness))
        val brightness = spinner(listOf(getString(R.string.night), getString(R.string.normal), getString(R.string.daylight)), body)
        brightness.setSelection(prefs.getInt("brightness", 1).coerceIn(0, 2))
        onSelection(brightness, s::setBrightness)
        text(getString(R.string.izis_open_go_board_edition_independent_community)).textSize = 13f
    }
    private fun providers(s: TrainingService) = listOf(
        Triple("desktop", getString(R.string.local_computer), s.desktopStatus),
        Triple("cloud", "Read19", s.cloud.status),
        Triple("kifubara", getString(R.string.kifubara_experimental), s.kifubara.status)
    )

    private fun connections(s: TrainingService) {
        val saved = s.credentials.get("desktop")?.let(::JSONObject)
        for ((id, name, status) in providers(s)) {
            if (id == "cloud") text(getString(R.string.online_ai_accounts_required_charges_may_apply)).apply { textSize = 14f }
            val card = column().apply { background = shape(palette.surface, palette.border) }
            body.addView(card)
            text(name, card).setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            val summary = text("", card).apply { textSize = 14f }
            connectionSummaries.add(summary to status)
            if (id == "desktop") {
                button(if (saved == null) getString(R.string.find_my_computer) else getString(R.string.test_connection), card) {
                    withComputer(s) {
                        s.desktopStatus.state = ConnectionState.CONNECTED
                        go("Connections")
                    }
                }.also { style(it, primary = true) }
                if (saved != null) row(card).also {
                    rowButton(it, getString(R.string.disconnect)) {
                        s.disconnect { go("Connections") }
                    }
                    rowButton(it, getString(R.string.forget_computer)) {
                        AlertDialog.Builder(this).setTitle(getString(R.string.forget_this_computer))
                            .setMessage(getString(R.string.your_games_stay_saved_you_ll_need))
                            .setNegativeButton(getString(R.string.cancel), null)
                            .setPositiveButton(getString(R.string.forget)) { _, _ -> safe { s.forgetDesktop(); go("Connections") } }.show()
                    }
                }
            } else {
                val configured = s.credentials.get(id) != null
                button(if (configured) getString(R.string.manage_connection) else getString(R.string.connect_to, name.substringBefore(" ·")), card) {
                    if (!configured) phoneSetup(s)
                    else AlertDialog.Builder(this).setTitle(name)
                        .setItems(arrayOf(getString(R.string.test_connection), getString(R.string.set_up_via_browser), getString(R.string.disconnect))) { _, i ->
                            safe { when (i) {
                                0 -> s.checkProvider(id)
                                1 -> phoneSetup(s)
                                else -> s.disconnect { go("Connections") }
                            } }
                        }.show()
                }
            }
            space(body, 6)
        }
        row().also {
            rowButton(it, getString(R.string.advanced_setup)) { go("Configure connections") }
            rowButton(it, getString(R.string.advanced_details)) { go("Connection details") }
        }
    }

    private fun configureConnections(s: TrainingService) {
        text(getString(R.string.use_your_phone)).setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        text(getString(R.string.connect_your_phone_to_the_same_local)).apply {
            textSize = 14f; setTextColor(palette.muted)
        }
        button(getString(R.string.configure_via_phone)) { phoneSetup(s) }.also { style(it, primary = true) }
        space(body, 13)
        text(getString(R.string.enter_on_izis)).setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        for ((id, name, _) in providers(s)) button(name) {
            val connected = when (id) {
                "desktop" -> s.desktopConnected
                "cloud" -> s.cloud.connected
                else -> s.kifubara.connected
            }
            if (connected) AlertDialog.Builder(this).setTitle(getString(R.string.disconnect_detail, name))
                .setMessage(getString(R.string.your_saved_game_will_be_available_when))
                .setNegativeButton(getString(R.string.cancel), null).setPositiveButton(getString(R.string.disconnect)) { _, _ ->
                    s.disconnect { if (page == "Configure connections" && !isFinishing && !isDestroyed) safe { manualProvider(s, id) } }
                }.show()
            else manualProvider(s, id)
        }
        button(getString(R.string.local_setup_instructions)) { localComputerHelp() }
    }

    internal fun configureProvider(s: TrainingService, id: String) {
        if (id == "desktop") withComputer(s) {
            s.desktopStatus.state = ConnectionState.CONNECTED
            Toast.makeText(this, getString(R.string.computer_connected), Toast.LENGTH_SHORT).show()
        } else phoneSetup(s)
    }

    private fun manualProvider(s: TrainingService, id: String) {
        when (id) {
            "desktop" -> desktopDialog(s)
            "cloud" -> credentialDialog(s)
            "kifubara" -> {
                val fields = column()
                text(getString(R.string.copy_your_personal_katago_websocket_url_from), fields)
                button(getString(R.string.kifubara_account_phone_qr), fields) { websiteOnPhone(getString(R.string.kifubara_account), "https://kifubara.app/") }
                val url = field(getString(R.string.personal_wss_url), fields, true)
                form(getString(R.string.kifubara_experimental), fields) {
                    s.configureKifubara(url.text.toString())
                    url.text.clear()
                }
            }
        }
    }

    private fun connectionDetails(s: TrainingService) {
        statusView = text("").apply { textSize = 14f }
        button(getString(R.string.disconnect_current_provider)) { s.disconnect() }
        button(getString(R.string.test_analysis_uses_a_small_amount_of)) { s.testAnalysis() }
        button(getString(R.string.refresh_read_usage)) { s.refreshUsage() }
    }

    private fun setupNetwork(): LinkAddress {
        val manager = getSystemService(ConnectivityManager::class.java)
        return (listOfNotNull(manager.activeNetwork) + manager.allNetworks).distinct()
            .firstNotNullOfOrNull { candidate ->
                val caps = manager.getNetworkCapabilities(candidate)
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true &&
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) != true) null
                else manager.getLinkProperties(candidate)?.linkAddresses?.firstOrNull {
                    it.address is Inet4Address && it.address.isSiteLocalAddress && it.prefixLength in 1..32
                }
            } ?: error(getString(R.string.connect_the_izis_board_to_local_wi))
    }

    private fun phoneSetup(s: TrainingService) {
        val network = setupNetwork()
        val address = network.address as Inet4Address
        val saved = s.credentials.get("desktop")?.let { JSONObject(it) }
        val fields = if (saved == null) emptyMap() else
            listOf("host", "port", "fingerprint").associateWith { saved.optString(it) }
        val content = column()
        val message = text(getString(R.string.starting_private_setup), content)
        val scroll = ScrollView(this).apply { addView(content) }
        val dialog = AlertDialog.Builder(this).setTitle(getString(R.string.configure_via_phone)).setView(scroll)
            .setNegativeButton(getString(R.string.close), null).create()
        setupDialog = dialog
        val handler = Handler(Looper.getMainLooper())
        val expire = Runnable {
            if (setupDialog === dialog) {
                dialog.dismiss()
                Toast.makeText(this, getString(R.string.phone_setup_expired), Toast.LENGTH_SHORT).show()
            }
        }
        dialog.setOnDismissListener {
            if (setupDialog === dialog) {
                setupDialog = null
                setupServer?.close()
                setupServer = null
            }
            handler.removeCallbacks(expire)
        }
        dialog.show()
        s.disconnect {
            if (setupDialog !== dialog) return@disconnect
            thread(name = "SmartGo phone setup", isDaemon = true) {
                try {
                    var savedProvider: String? = null
                    val (tls, fingerprint, cleanup) = phoneSetupTls(address.hostAddress!!)
                    try {
                        PhoneSetupServer(::getString, tls, address, network.prefixLength, fields, { provider, submitted ->
                            val apply = FutureTask {
                                if (setupDialog !== dialog) false
                                else runCatching {
                                    s.configureFromPhone(provider, submitted)
                                    savedProvider = provider
                                    true
                                }.getOrDefault(false)
                            }
                            handler.post(apply)
                            try { apply.get(3, TimeUnit.SECONDS) }
                            catch (_: Exception) { apply.cancel(false); false }
                        }, language = resources.configuration.locales[0].toLanguageTag(), discover = { DesktopConnection.discover(address, network.prefixLength) }).use { server ->
                            val qr = qrBitmap(server.url)
                            handler.post {
                                if (setupDialog !== dialog) server.close()
                                else {
                                    setupServer = server
                                    message.text = getString(R.string.scan_with_your_phone_or_open_the)
                                    content.addView(ImageView(this).apply {
                                        setImageBitmap(qr)
                                        contentDescription = getString(R.string.phone_setup_qr_code)
                                    }, LinearLayout.LayoutParams(-1, dp(230)))
                                    text(getString(R.string.if_your_browser_warns_you_check_its), content)
                                    button(getString(R.string.advanced_details), content) {
                                        text("${server.url}\nSHA-256\n$fingerprint", content).setTextIsSelectable(true)
                                    }
                                    handler.postDelayed(expire, 300_000)
                                }
                            }
                            val savedOnPhone = server.serve()
                            handler.post {
                                if (setupDialog === dialog) {
                                    dialog.dismiss()
                                    if (savedOnPhone) {
                                        go("Connections")
                                        val id = savedProvider
                                        if (id != null && id != "desktop" && !s.gameInProgress && !s.finishedGame) {
                                            val name = providers(s).first { it.first == id }.second
                                            AlertDialog.Builder(this).setTitle(R.string.connection_settings_saved)
                                                .setMessage(getString(R.string.check_saved_provider, name))
                                                .setPositiveButton(R.string.test_connection) { _, _ -> safe { s.checkProvider(id) } }
                                                .setNegativeButton(R.string.test_later, null).show()
                                        } else Toast.makeText(this, R.string.connection_settings_saved, Toast.LENGTH_LONG).show()
                                    } else Toast.makeText(this, getString(R.string.phone_setup_expired), Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    } finally { cleanup() }
                } catch (_: Exception) {
                    handler.post {
                        if (setupDialog === dialog) message.text = getString(R.string.could_not_start_secure_phone_setup_use)
                    }
                }
            }
        }
    }

    internal fun field(label: String, parent: LinearLayout, secret: Boolean = false, value: String = ""): EditText {
        val caption = text(label, parent)
        return EditText(this).apply {
            id = View.generateViewId()
            caption.labelFor = id
            setSingleLine(true); setText(value); minHeight = dp(48)
            inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            if (android.os.Build.VERSION.SDK_INT >= 26) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            isSaveEnabled = !secret; parent.addView(this)
        }
    }
    internal fun form(title: String, fields: LinearLayout, submit: () -> Unit) {
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(ScrollView(this).apply { addView(fields) })
            .setNegativeButton(getString(R.string.cancel), null).setPositiveButton(getString(R.string.save), null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { safe { submit(); dialog.dismiss(); refresh() } } }
        dialog.show(); dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    private fun credentialDialog(s: TrainingService) {
        val fields = column()
        text(getString(R.string.paste_the_analysis_key_or_katrain_websocket), fields)
        button(getString(R.string.read_account_phone_qr), fields) { websiteOnPhone(getString(R.string.read_account), "https://read19.com/") }
        val key = field(getString(R.string.analysis_key_or_wss_url), fields, true)
        form("Read19", fields) { s.configureCloud(key.text.toString()); key.text.clear() }
    }
    private fun desktopDialog(s: TrainingService, address: String? = null, paired: () -> Unit = {}) {
        val fields = column()
        val saved = s.credentials.get("desktop")?.let { JSONObject(it) }
        text(getString(R.string.open_advanced_pairing_in_the_desktop_companion) +
            if (saved != null) getString(R.string.for_the_same_certificate_you_can_leave) else "", fields)
        lateinit var search: Button
        val host = field(getString(R.string.computer_ip_hostname), fields, value = address ?: saved?.optString("host").orEmpty())
        val port = field(getString(R.string.control_port), fields, value = (if (address != null) 8767 else saved?.optInt("port") ?: 8767).toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        search = button(getString(R.string.find_local_computer), fields) {
            val network = setupNetwork()
            search.isEnabled = false
            search.text = getString(R.string.searching)
            thread {
                val hosts = runCatching { DesktopConnection.discover(network.address as Inet4Address, network.prefixLength) }.getOrDefault(emptyList())
                runOnUiThread {
                    if (!search.isAttachedToWindow || isFinishing || isDestroyed) return@runOnUiThread
                    search.isEnabled = true
                    search.text = getString(R.string.find_local_computer)
                    fun select(address: String) { host.setText(address); port.setText("8767") }
                    when (hosts.size) {
                        0 -> AlertDialog.Builder(this).setTitle(getString(R.string.no_local_computer_found))
                            .setMessage(getString(R.string.start_the_desktop_companion_on_the_same))
                            .setPositiveButton(getString(R.string.ok), null).show()
                        1 -> select(hosts.single())
                        else -> AlertDialog.Builder(this).setTitle(getString(R.string.choose_a_computer))
                            .setItems(hosts.toTypedArray()) { _, i -> select(hosts[i]) }.show()
                    }
                }
            }
        }
        val pin = field(getString(R.string.certificate_fingerprint), fields, value = saved?.optString("fingerprint").orEmpty())
        val token = field(getString(R.string.pairing_key), fields, true)
        form(getString(R.string.local_computer), fields) {
            s.configureFromPhone("desktop", mapOf("host" to host.text.toString().trim(), "port" to port.text.toString().trim(),
                "fingerprint" to pin.text.toString().trim(), "token" to token.text.toString().trim()))
            token.text.clear(); paired()
        }
    }
    private fun help() {
            AlertDialog.Builder(this).setTitle(getString(R.string.physical_board_help))
                .setMessage(getString(R.string.dim_green_marks_the_board_boundary_and))
                .setPositiveButton(getString(R.string.ok), null).show()
    }
    private fun match(s: TrainingService) {
        if (page == "Match") {
            playerPanels.addAll(gamePlayerPanels())
        } else {
            val tabs = row()
            val labels = listOf(R.string.best, R.string.policy, R.string.quality, R.string.ownership, R.string.winrate)
            for ((index, name) in listOf("Best", "Policy", "Quality", "Ownership", "Winrate").withIndex()) {
                analysisTabs[name] = rowButton(tabs, getString(labels[index]), if (name == "Ownership") 1.4f else 1f, 11f) {
                    analysisPoint = null
                    if (name == "Winrate") {
                        if (!s.showWinrate) s.toggleWinrate()
                    } else {
                        val mode = BoardAnalysis.values()[analysisTabs.keys.indexOf(name)]
                        if (s.visualization != mode) s.selectVisualization(mode)
                    }
                }
            }
        }
        boardView = gameBoard().apply { if (page == "Analysis") onPoint = { point -> analysisPoint = point; refresh() } }
        if (page == "Match") {
            statusView = gameStatus().also { status ->
                (status.parent as? LinearLayout)?.removeView(status)
                dock.addView(status)
            }
            teachingAlert = text("").apply { textSize = 14f; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
            keepMove = button(getString(R.string.keep_my_move)) { s.keepTeachingMove() }
            row(dock).also {
                moveButtons.add(rowButton(it, getString(R.string.undo)) { s.action("undo") })
                moveButtons.add(rowButton(it, getString(R.string.pass)) { s.action("pass") })
                moveButtons.add(rowButton(it, getString(R.string.resign), dangerous = true) { resign(s) })
            }
            resultButton = button(getString(R.string.score_game), dock) { if (s.finishedGame) go("Result") else scoring(s) }
        } else {
            val graphPanel = column().apply {
                background = shape(palette.surface, palette.border)
                setPadding(dp(8), dp(3), dp(8), dp(3))
            }
            body.addView(graphPanel)
            winrateLabel = text(getString(R.string.winrate), graphPanel).apply { textSize = 13f }
            winrateGraph = WinrateGraph(this, palette.jade, palette.muted).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            graphPanel.addView(winrateGraph, LinearLayout.LayoutParams(-1, dp(68)))
            space(body, 6)
            val report = column().apply { background = shape(palette.surface, palette.border) }
            body.addView(report)
            analysisTitle = text("", report).apply { setTypeface(Typeface.DEFAULT, Typeface.BOLD); textSize = 15f }
            detailsView = text("", report).apply {
                textSize = 14f
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            analysisBar = row(report)
            button(getString(R.string.analysis_tools), report) {
                AlertDialog.Builder(this).setTitle(getString(R.string.analysis_tools))
                    .setItems(arrayOf(getString(R.string.suggested_sequences), getString(R.string.regional_analysis_local))) { _, i ->
                        safe { studyUi.matchAnalysis(s, i == 1) }
                    }.show()
            }
            if (s.review || s.desktop?.optBoolean("review") == true) {
                row().also {
                    rowButton(it, getString(R.string.previous)) { s.reviewStep(-1) }
                    rowButton(it, getString(R.string.next)) { s.reviewStep(1) }
                }
            } else if (!s.finishedGame) {
                undoFromAnalysis = button(getString(R.string.go_back_in_match)) {
                    val current = if (s.remoteGame) s.game?.moves?.size ?: 0 else s.desktop?.optInt("depth") ?: 0
                    fun rewind(toMove: Int? = null) {
                        s.action("undo", toMove = toMove) { ok -> if (ok) go("Match") else showNotice(s) }
                    }
                    if (current > 0 && (s.remoteGame || s.desktop?.optJSONObject("capabilities")?.optBoolean("undo_to") == true)) {
                        val panel = column()
                        text(getString(R.string.choose_a_move_to_return_to_then), panel)
                        val picker = NumberPicker(this).apply {
                            minValue = 0; maxValue = current - 1; wrapSelectorWheel = false; value = current - 1
                            contentDescription = getString(R.string.move_number)
                        }
                        panel.addView(picker, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER })
                        AlertDialog.Builder(this).setTitle(getString(R.string.go_back_to_move)).setView(panel)
                            .setNegativeButton(getString(R.string.cancel), null).setPositiveButton(getString(R.string.go_back)) { _, _ ->
                                safe { rewind(picker.value) }
                            }.show()
                    } else rewind()
                }
            }
            retryAnalysis = button(getString(R.string.analyze_position)) {
                withComputer(s, s.profile == "desktop" && !s.desktopConnected) {
                    if (s.profile == "desktop" && !s.desktopConnected) {
                        val record = requireNotNull(s.desktop?.optJSONObject("record"))
                        s.resumeSaved(JSONObject(record.toString()).put("profile", "desktop"), s.finishedGame) { ok ->
                            if (ok) s.analyzePosition() else showNotice(s)
                        }
                    } else s.analyzePosition()
                }
            }
        }
    }

    internal fun gameBoard(): GoBoardView {
        space(body, 10)
        val board = GoBoardView(this)
        val boardDp = minOf(resources.configuration.screenWidthDp - 28,
            resources.configuration.screenHeightDp - 230).coerceAtLeast(160)
        body.addView(board, LinearLayout.LayoutParams(-1, dp(boardDp)))
        space(body, 10)
        return board
    }

    internal fun gameStatus() = text("").apply {
        textSize = 14f; setTextColor(palette.warning); background = shape(palette.warningSurface)
        setPadding(dp(12), dp(8), dp(12), dp(8)); minHeight = dp(40)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    internal fun gamePlayerPanels(): List<LinearLayout> {
        val players = row()
        return List(2) { index ->
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(10), dp(8))
                listOf(13f, 17f, 12f).forEachIndexed { i, size ->
                    addView(TextView(this@MainActivity).apply {
                        textSize = size
                        if (i != 2) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                        setTextColor(if (i == 1) palette.text else palette.muted)
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        setPadding(0, dp(1), 0, dp(1))
                    })
                }
                players.addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (index == 1) marginStart = dp(8)
                })
            }
        }
    }

    internal fun updatePlayerPanel(panel: LinearLayout, color: Int, active: Boolean, label: String, details: String) {
        if (panel.tag != active) {
            panel.tag = active
            panel.background = shape(if (active) palette.jadeSurface else palette.surface, if (active) palette.jade else palette.border)
            (panel.getChildAt(0) as TextView).apply {
                showText(if (color == 1) getString(R.string.black) else getString(R.string.white))
                setTextColor(if (active) palette.jade else palette.muted)
            }
        }
        (panel.getChildAt(1) as TextView).showText(label)
        (panel.getChildAt(2) as TextView).showText(details)
    }

    private fun TextView.showText(value: String) {
        if (text.toString() != value) text = value
    }
    private fun resign(s: TrainingService) {
        val dialog = AlertDialog.Builder(this).setTitle(getString(R.string.resign_this_game))
            .setMessage(getString(R.string.your_opponent_wins_the_game_will_be))
            .setNegativeButton(getString(R.string.cancel), null).setPositiveButton(getString(R.string.resign), null).show()
        val confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        fun failed(message: String) {
            dialog.setMessage(message.ifBlank { getString(R.string.unable_to_confirm_resignation_check_the_connection) })
            dialog.setCancelable(true); confirm.isEnabled = true; cancel.isEnabled = true
        }
        confirm.setOnClickListener {
            dialog.setMessage(getString(R.string.saving_the_result))
            dialog.setCancelable(false); confirm.isEnabled = false; cancel.isEnabled = false
            try { s.action("resign") { ok -> if (ok) { dialog.dismiss(); go("Result") } else failed(s.notice) } }
            catch (e: Exception) { failed(e.message.orEmpty()) }
        }
    }
    private fun spinner(values: List<String>, parent: LinearLayout) = Spinner(this).apply {
        adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, values)
        minimumHeight = dp(48); parent.addView(this)
    }
    private fun onSelection(spinner: Spinner, selected: (Int) -> Unit) {
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = selected(position)
        }
    }

    private fun GameRules.title() = getString(if (this == GameRules.JAPANESE) R.string.japanese else R.string.chinese_rules)

    private fun newGame(s: TrainingService) {
        var provider = s.profile
        var engine = uiPrefs.getString("v05.engine", if (uiPrefs.getInt("v04.program", 0) == 1) "katrain" else "katago") ?: "katago"
        var size = uiPrefs.getInt("$provider.size", 19).takeIf { it in listOf(9, 13, 19) } ?: 19
        var color = uiPrefs.getString("$provider.color", "B") ?: "B"
        val preferredRules = if (provider == "desktop") GameRules.JAPANESE else GameRules.CHINESE
        var rules = GameRules.read(uiPrefs.getString("v05.rules", preferredRules.sgf) ?: preferredRules.sgf)
        var handicap = 0
        var komi = uiPrefs.getString("v05.komi", null)?.toDoubleOrNull() ?: rules.defaultKomi
        var advanced = false
        var strength = uiPrefs.getString("v08.strength", "full") ?: "full"
        var rank = uiPrefs.getString("v05.rank", "7k") ?: "7k"
        var style = uiPrefs.getString("opponentStyle", "").orEmpty().takeIf { it in opponentStyles }.orEmpty()
        var year = uiPrefs.getString("proYear", "1950").orEmpty()
        var ranked = uiPrefs.getBoolean("v05.ranked", true)
        var teaching = uiPrefs.getBoolean("v05.teaching", false)
        val teachingModes = linkedMapOf("interactive" to getString(R.string.interactive), "feedback" to getString(R.string.feedback_only), "review" to getString(R.string.review_afterward))
        var behavior = uiPrefs.getString("teachingBehavior", "interactive") ?: "interactive"
        var threshold = uiPrefs.getString("v04.threshold", "3.0")?.toDoubleOrNull() ?: 3.0
        var depth = s.depth
        val root = column().apply { setBackgroundColor(palette.background) }
        val scroll = ScrollView(this)
        val fields = column()
        scroll.addView(fields)
        lateinit var dialog: android.app.Dialog
        title(root, getString(R.string.new_game_detail)) { dialog.dismiss() }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val notice = text("", root).apply { textSize = 13f; setTextColor(palette.warning); visibility = View.GONE }
        val localHelp = button(getString(R.string.how_to_start_local_computer), root) { localComputerHelp() }
            .apply { visibility = View.GONE }
        val start = button(getString(R.string.start_game), root) {}.apply { style(this, primary = true); textSize = 18f; minHeight = dp(54) }

        fun heading(value: String) {
            text(value, fields).apply {
                textSize = 13f; setTextColor(palette.muted); setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setPadding(0, dp(5), 0, dp(3))
            }
        }
        fun numberEditor(name: String, old: Double, min: Double, max: Double, set: (Double) -> Unit) {
            val numberFields = column()
            val entry = field(name, numberFields, value = old.toString()).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            }
            form(name, numberFields) {
                val value = entry.text.toString().toDoubleOrNull()
                require(value != null && value in min..max) { getString(R.string.enter_a_value_between_and, min.toString(), max.toString()) }
                set(value)
            }
        }

        fun draw() {
            fields.removeAllViews()
            val local = provider == "desktop"
            if (!local && handicap > 0) { handicap = 0; komi = rules.defaultKomi }
            val kaTrain = local && engine == "katrain"
            heading(getString(R.string.board_size))
            row(fields).also { sizes ->
                for (n in listOf(9, 13, 19)) {
                    val tile = rowButton(sizes, "$n×$n", selected = n == size) { size = n; draw() }
                    tile.setCompoundDrawablesWithIntrinsicBounds(BoardTile(n, if (n == size) palette.jade else palette.muted, dp(28)), null, null, null)
                    tile.setPadding(dp(7), 0, dp(5), 0)
                }
            }
            heading(getString(R.string.ai_provider))
            row(fields).also {
                rowButton(it, getString(R.string.local_computer), 1.55f, 13f, local) { provider = "desktop"; draw() }
                rowButton(it, "Read19", 1f, 13f, provider == "cloud") { provider = "cloud"; draw() }
                rowButton(it, if (provider == "kifubara") "Kifubara ▾" else "Kifubara ▾", 1.05f, 13f, provider == "kifubara") {
                    AlertDialog.Builder(this).setTitle(getString(R.string.more_providers))
                        .setItems(arrayOf(getString(R.string.kifubara_experimental), getString(R.string.manage_connections))) { _, i ->
                            if (i == 0) { provider = "kifubara"; draw() } else { dialog.dismiss(); go("Connections") }
                        }.show()
                }
            }
            if (s.credentials.get(provider).isNullOrBlank()) button(getString(R.string.set_up, if (local) getString(R.string.local_computer) else if (provider == "cloud") "Read19" else "Kifubara"), fields) { configureProvider(s, provider) }
            if (local) {
                heading(getString(R.string.engine))
                row(fields).also {
                    rowButton(it, "KataGo", selected = !kaTrain) { engine = "katago"; draw() }
                    rowButton(it, "KaTrain", selected = kaTrain) { engine = "katrain"; draw() }
                }
            }
            if (kaTrain) {
                button(getString(R.string.playing_style, getString(opponentStyles.getValue(style))), fields) {
                    val styles = arrayOf(getString(R.string.standard_select_strength_or_approximate_rank),
                        getString(R.string.human_like_human_sl_rank_profile), getString(R.string.simple_prefer_settled_positions),
                        getString(R.string.territory_secure_points), getString(R.string.influence_build_outside_strength),
                        getString(R.string.historical_pro_human_sl_era_profile), getString(R.string.katajigo_aim_to_win_by_half_a))
                    AlertDialog.Builder(this).setTitle(getString(R.string.katrain_playing_style)).setItems(styles) { _, i ->
                        style = opponentStyles.keys.elementAt(i)
                        draw()
                    }.show()
                }
                if (style == "pro") button(getString(R.string.professional_games, year), fields) {
                    val years = arrayOf("1850", "1900", "1950", "1990", "2010", "2020")
                    AlertDialog.Builder(this).setTitle(getString(R.string.human_sl_era)).setItems(years) { _, i ->
                        year = years[i]; draw()
                    }.show()
                }
            }
            if (kaTrain && (style == "human" || style.isEmpty() && ranked)) {
                heading(if (style == "human" || rankNumber(rank) !in -2..15) getString(R.string.human_sl_profile) else getString(R.string.approximate_rank))
                row(fields).also { ranks ->
                    val defaults = listOf("16k", "10k", "7k", "3k", "1d")
                    val presets = if (rank in defaults) defaults else defaults.take(4) + rank
                    presets.forEach { value -> rowButton(ranks, value, size = 13f, selected = rank == value) { rank = value; draw() } }
                    rowButton(ranks, "+", size = 18f) {
                        val items = arrayOf("20k", "5k", "2d", "4d", getString(R.string.custom_rank), getString(R.string.unranked_strength))
                            .take(if (style == "human") 5 else 6).toTypedArray()
                        AlertDialog.Builder(this).setTitle(getString(R.string.opponent_rank)).setItems(items) { _, i ->
                            when (i) {
                                4 -> {
                                    val custom = column()
                                    val entry = field(getString(R.string.rank_e_g_k_or_d), custom, value = rank)
                                    form(getString(R.string.custom_rank), custom) {
                                        val value = entry.text.toString().trim().lowercase(java.util.Locale.ROOT)
                                        rankNumber(value); rank = value; draw()
                                    }
                                }
                                5 -> { ranked = false; draw() }
                                else -> { rank = items[i]; draw() }
                            }
                        }.show()
                    }.contentDescription = getString(R.string.more_ranks)
                }
            } else if (!kaTrain || style.isEmpty()) {
                heading(getString(R.string.playing_strength))
                row(fields).also {
                    rowButton(it, getString(R.string.standard), selected = strength == "full") { strength = "full"; draw() }
                    rowButton(it, getString(R.string.reduced_search), selected = strength == "limited") { strength = "limited"; draw() }
                    if (kaTrain) rowButton(it, getString(R.string.ranked)) { ranked = true; draw() }
                }
            }
            if (kaTrain) {
                space(fields, 7)
                fields.addView(Switch(this).apply {
                    text = getString(R.string.teaching); setTextColor(palette.text); setPadding(dp(12), 0, dp(12), 0)
                    background = shape(palette.surface, palette.border); minHeight = dp(48); isChecked = teaching
                    setOnCheckedChangeListener { _, checked -> teaching = checked; draw() }
                }, LinearLayout.LayoutParams(-1, dp(48)))
                if (teaching) button(getString(R.string.teaching_detail, teachingModes[behavior]), fields) {
                    AlertDialog.Builder(this).setTitle(getString(R.string.teaching_behavior))
                        .setItems(teachingModes.values.toTypedArray()) { _, i ->
                            behavior = teachingModes.keys.elementAt(i); draw()
                        }.show()
                }
                if (teaching && behavior != "review") button(getString(R.string.mistake_threshold_points, formatPoints(threshold)), fields) {
                    numberEditor(getString(R.string.mistake_threshold_in_points), threshold, 0.0, 100.0) { threshold = it; draw() }
                }
            }
            heading(getString(R.string.play_as))
            row(fields).also {
                for ((key, title) in listOf("B" to getString(R.string.black_detail), "W" to getString(R.string.white_detail), "random" to getString(R.string.random))) {
                    rowButton(it, title, selected = color == key) { color = key; draw() }
                }
            }
            button((if (advanced) getString(R.string.hide_options) else getString(R.string.game_options)) + getString(R.string.komi, rules.title(), formatPoints(komi)), fields) { advanced = !advanced; draw() }
            if (!advanced) return
            if (local) {
                button(if (handicap == 0) getString(R.string.handicap_even_game) else getString(R.string.handicap_black_stones, handicap), fields) {
                    val counts = listOf(0) + (2..9)
                    AlertDialog.Builder(this).setTitle(getString(R.string.fixed_handicap))
                        .setItems(counts.map { if (it == 0) getString(R.string.even_game) else getString(R.string.black_stones, it) }.toTypedArray()) { _, i ->
                            handicap = counts[i]
                            komi = if (handicap > 0) 0.5 else rules.defaultKomi
                            draw()
                        }.show()
                }
                if (handicap > 0) text(getString(R.string.start_with_an_empty_board_place_black, handicap), fields)
            }
            heading(getString(R.string.rules_and_komi))
            row(fields).also {
                GameRules.values().forEach { candidate ->
                    rowButton(it, candidate.title(), size = 13f, selected = candidate == rules) {
                        if (rules != candidate) { rules = candidate; komi = if (handicap > 0) 0.5 else candidate.defaultKomi; draw() }
                    }
                }
                rowButton(it, getString(R.string.komi_detail, formatPoints(komi)), 1.1f, 13f) {
                    numberEditor(getString(R.string.komi_detail_detail), komi, -100.0, 100.0) { komi = it; draw() }
                }
            }
            val depths = listOf(getString(R.string.fast_visits), getString(R.string.balanced_visits), getString(R.string.deep_visits))
            button(getString(R.string.analysis_depth_detail, depths[depth]), fields) {
                AlertDialog.Builder(this).setTitle(getString(R.string.analysis_depth))
                    .setSingleChoiceItems(depths.toTypedArray(), depth) { picker, index ->
                        depth = index; picker.dismiss(); draw()
                    }.setNegativeButton(getString(R.string.cancel), null).show()
            }
        }

        dialog = android.app.Dialog(this).apply {
            setContentView(root)
            window?.setBackgroundDrawableResource(android.R.color.transparent)
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        draw()
        start.setOnClickListener {
            val kaTrain = provider == "desktop" && engine == "katrain"
            val useTeaching = kaTrain && teaching
            val useRank = kaTrain && (style == "human" || style.isEmpty() && ranked)
            val strategy = when {
                kaTrain && style.isNotEmpty() -> style
                useRank && rankNumber(rank) !in -2..15 -> "human"
                useRank -> "rank"
                else -> strength
            }
            val options = JSONObject().put("program", if (kaTrain) "katrain" else "katago")
                .put("strength", strategy).put("rank", if (useRank) rank else if (strategy == "pro") year else "")
                .put("threshold", if (useTeaching) threshold else JSONObject.NULL)
                .put("teaching", if (useTeaching) behavior else null)
                .put("handicap", handicap)
                .put("rules", rules.sgf.lowercase(java.util.Locale.ROOT)).put("komi", komi)
            start.isEnabled = false; dialog.setCancelable(false)
            localHelp.visibility = View.GONE
            notice.visibility = View.VISIBLE
            notice.text = if (provider == "desktop") getString(R.string.connecting_to_local_computer) else getString(R.string.connecting)
            fun failed(message: String) {
                notice.text = message.ifBlank { getString(R.string.check_the_connection_and_physical_board) }
                if (provider == "desktop") localHelp.visibility = View.VISIBLE
                start.isEnabled = true; dialog.setCancelable(true)
            }
            withComputer(s, provider == "desktop", { failed(getString(R.string.connection_cancelled)) }) {
                try {
                    s.startAgainst(provider, size, color, useTeaching, "ai:default", options, depth) { ok ->
                        if (ok) {
                            uiPrefs.edit().putString("v08.strength", strength).putString("v05.engine", engine).putString("v05.rank", rank)
                                .putString("opponentStyle", style).putString("proYear", year)
                                .putBoolean("v05.ranked", ranked).putBoolean("v05.teaching", teaching)
                                .putString("teachingBehavior", behavior)
                                .putString("v04.threshold", threshold.toString()).putString("v05.rules", rules.sgf)
                                .putString("v05.komi", (if (handicap > 0) rules.defaultKomi else komi).toString()).apply()
                            dialog.dismiss(); go("Match")
                        } else failed(s.notice)
                    }
                } catch (e: Exception) { failed(e.message.orEmpty()) }
            }
        }
        dialog.show()
        dialog.window?.setLayout(-1, -1)
    }

    @Volatile private var localDialog: AlertDialog? = null

    internal fun withComputer(s: TrainingService, local: Boolean = true, cancelled: () -> Unit = {}, run: () -> Unit) {
        if (!local) { run(); return }
        if (localDialog != null) { cancelled(); return }
        val fields = column()
        val message = text(getString(R.string.connecting_to_local_computer), fields)
        val choices = column()
        fields.addView(choices)
        val dialog = AlertDialog.Builder(this).setTitle(getString(R.string.local_katago)).setView(ScrollView(this).apply { addView(fields) })
            .setNegativeButton(getString(R.string.cancel), null).create()
        localDialog = dialog
        var generation = 0
        var continued = false
        dialog.setOnDismissListener {
            if (localDialog === dialog) localDialog = null
            if (!continued) cancelled()
        }
        dialog.show()
        fun current() = dialog.isShowing && visible && localDialog === dialog
        fun attempt(target: Inet4Address? = null) {
            val version = ++generation
            val saved = s.credentials.get("desktop")?.let(::JSONObject)
            choices.removeAllViews()
            message.text = if (target != null || saved == null) getString(R.string.looking_for_computers) else getString(R.string.connecting_to_your_computer)
            val network = runCatching { setupNetwork() }.getOrNull()
            fun pair(host: String? = null) {
                if (current()) desktopDialog(s, host) { if (current()) attempt() }
            }
            thread {
                fun active() = localDialog === dialog && generation == version
                var hosts = emptyList<Computer>()
                var problem = getString(R.string.we_couldn_t_find_your_computer)
                fun verify(profile: JSONObject): Boolean {
                    val client = DesktopConnection(profile.getString("host"), profile.getInt("port"),
                        profile.getString("fingerprint"), profile.getString("token"))
                    val deadline = android.os.SystemClock.elapsedRealtime() + 60000
                    while (active()) {
                        val caps = client.request(s.envelope("study_capabilities"))
                        if (!caps.optBoolean("starting")) {
                            check(caps.optBoolean("local")) { getString(R.string.start_the_companion_with_local_katago) }
                            return true
                        }
                        check(android.os.SystemClock.elapsedRealtime() < deadline) { getString(R.string.katago_startup_timed_out) }
                        runOnUiThread { if (current()) message.text = getString(R.string.starting_katago) }
                        Thread.sleep(500)
                    }
                    return false
                }
                val result = runCatching {
                    if (target == null && saved != null) {
                        try {
                            if (verify(saved)) return@runCatching saved
                        } catch (e: Exception) {
                            if (e is javax.net.ssl.SSLException) problem = getString(R.string.your_computer_s_identity_may_have_changed)
                            else if (e is DesktopAuthenticationRejected) problem = getString(R.string.your_computer_no_longer_recognizes_this_board)
                            else if (e is java.net.SocketTimeoutException) problem = getString(R.string.companion_not_responding)
                        }
                    }
                    if (network != null && active()) hosts = DesktopConnection.computers(network.address as Inet4Address, network.prefixLength, target)
                    if (target == null && saved != null) for (computer in hosts) {
                        val host = computer.host
                        if (!active() || host == saved.optString("host")) continue
                        val candidate = JSONObject(saved.toString()).put("host", host).put("port", 8767)
                        if (runCatching { verify(candidate) }.getOrDefault(false)) return@runCatching candidate
                    }
                    null
                }
                runOnUiThread {
                    if (!current() || version != generation) return@runOnUiThread
                    val profile = result.getOrNull()
                    if (profile != null && saved?.toString() == s.credentials.get("desktop")) {
                        val failure = runCatching {
                            if (profile !== saved) s.configureDesktop(profile)
                        }.exceptionOrNull()
                        if (failure == null) {
                            continued = true
                            localDialog = null
                            dialog.dismiss()
                            safe(run)
                            return@runOnUiThread
                        }
                        problem = failure.message.orEmpty()
                    }
                    message.text = if (hosts.isEmpty()) getString(R.string.start_izis_open_companion_and_connect_both, problem)
                        else (if (saved == null) "" else "$problem\n") + getString(R.string.choose_your_computer)
                    fun requestPairing(computer: Computer) {
                        choices.removeAllViews()
                        message.text = getString(R.string.requesting_permission)
                        var code = ""
                        thread {
                            val pairing = runCatching {
                                DesktopConnection.pair(computer) { number ->
                                    code = number
                                    runOnUiThread {
                                        if (current() && version == generation)
                                            message.text = getString(R.string.compare_with_choose_yes_on_your_computer, computer.name, number)
                                    }
                                }
                            }
                            runOnUiThread finish@{
                                if (!current() || version != generation) return@finish
                                val paired = pairing.getOrNull()
                                if (paired == null) {
                                    message.text = getString(R.string.connection_declined_busy_or_expired_check_companion)
                                    button(getString(R.string.retry), choices) { attempt() }
                                } else {
                                    message.text = getString(R.string.did_show_the_same_number, computer.name, code)
                                    button(getString(R.string.numbers_match_connect), choices) {
                                        check(saved?.toString() == s.credentials.get("desktop")) { getString(R.string.connection_changed_retry) }
                                        s.configureDesktop(paired)
                                        attempt()
                                    }
                                    button(getString(R.string.different_numbers_reject), choices) { dialog.dismiss() }
                                }
                            }
                        }
                    }
                    hosts.forEachIndexed { index, computer ->
                        if (computer.pin.isEmpty()) text(getString(R.string.update_the_older_companion_to_use_code), choices)
                        else button(getString(R.string.connect, computer.name) + if (hosts.count { it.name == computer.name } > 1) " (${index+1})" else "", choices) {
                            if (saved == null) requestPairing(computer)
                            else AlertDialog.Builder(this).setTitle(getString(R.string.replace_the_saved_connection))
                                .setMessage(getString(R.string.this_may_be_a_different_computer_continue))
                                .setNegativeButton(getString(R.string.cancel), null)
                                .setPositiveButton(getString(R.string.pair_again)) { _, _ -> if (current()) requestPairing(computer) }.show()
                        }
                    }
                    button(getString(R.string.retry), choices) { attempt() }
                    button(getString(R.string.installation_guide_qr), choices) { localComputerHelp() }
                    button(getString(R.string.advanced_setup), choices) {
                        val content = column()
                        val host = field(getString(R.string.computer_address_on_this_wi_fi), content)
                        host.inputType = InputType.TYPE_CLASS_PHONE
                        AlertDialog.Builder(this).setTitle(getString(R.string.find_by_address)).setView(content)
                            .setNegativeButton(getString(R.string.cancel), null)
                            .setNeutralButton(getString(R.string.legacy_setup)) { _, _ -> pair() }
                            .setPositiveButton(getString(R.string.find)) { _, _ -> safe {
                                val ip = host.text.toString().trim()
                                require(android.util.Patterns.IP_ADDRESS.matcher(ip).matches() && ':' !in ip) { getString(R.string.check_the_computer_address) }
                                attempt(java.net.InetAddress.getByName(ip) as Inet4Address)
                            } }.show()
                    }
                }
            }
        }
        attempt()
    }

    internal fun continueGame(s: TrainingService, record: JSONObject) {
        withComputer(s, record.optString("profile") == "desktop") {
            s.resumeSaved(record) { ok -> if (ok) go("Match") else showNotice(s) }
        }
    }

    private fun localComputerHelp() = websiteOnPhone(getString(R.string.install_and_run_local_katago),
        "https://github.com/pedante/IZIS-Open/blob/smart-go-v0.9.2/smart-go/desktop/QUICKSTART.md")
    private data class ScreenPosition(
        val size: Int, val rules: GameRules, val komi: Double, val stones: IntArray, val physical: IntArray?,
        val captures: IntArray, val human: Int, val opponent: String, val lastMove: Int?,
        val result: String?, val score: GameScore?
    )

    private fun screenPosition(s: TrainingService): ScreenPosition? {
        if (s.remoteGame) {
            val game = s.game ?: return null
            return ScreenPosition(game.size, game.rules, game.komi, game.board, s.sync.observed, game.captures(),
                game.human, "KataGo", game.moves.lastOrNull()?.point, game.result, game.finalScore)
        }
        val state = s.desktop ?: return null
        val size = state.optJSONArray("board_size")?.optInt(0) ?: return null
        if (size !in listOf(9, 13, 19)) return null
        val record = state.optJSONObject("record") ?: return null
        fun stones(key: String) = IntArray(size * size).also { result ->
            val positions = state.optJSONArray(key) ?: return@also
            for (i in 0 until positions.length()) {
                val stone = positions.optJSONArray(i) ?: continue
                val x = stone.optInt(0, -1); val y = stone.optInt(1, -1)
                if (x in 0 until size && y in 0 until size) result[y * size + x] = if (stone.optString(2) == "B") 1 else 2
            }
        }
        val human = if (record.optJSONObject("players")?.optJSONObject("B")?.optString("player_type") == "player:human") 1 else 2
        val settings = record.optJSONObject("smartgo")
        val opponent = if (settings?.optString("program") == "katrain") {
            settings.opponentName(this)
        } else "KataGo"
        val rules = runCatching { GameRules.read(state.optString("game_rules", "Japanese")) }.getOrDefault(GameRules.JAPANESE)
        val physical = s.hardware.observed?.let { observed ->
            IntArray(size * size) { observed[BoardPosition.fullPoint(it, size)] }
        }
        val score = record.optJSONObject("score")?.let { runCatching { GameScore.restore(it) }.getOrNull() }
        return ScreenPosition(size, rules, state.optDouble("komi", rules.defaultKomi), stones("stones"),
            physical, intArrayOf(0, state.optInt("captures_black"), state.optInt("captures_white")),
            human, opponent, movePoint(state.optString("move"), size),
            state.optString("result").takeIf { it.isNotBlank() && it != "null" }, score)
    }

    internal fun chooseOpponentSpeed(current: String?, selected: (OpponentSpeed) -> Unit) {
        val options = OpponentSpeed.entries
        val checked = options.indexOfFirst { it.name == current }
        AlertDialog.Builder(this).setTitle(getString(R.string.ai_playing_speed_next_search))
            .setSingleChoiceItems(options.map { getString(R.string.up_to_visits, getString(it.label), it.visits) }.toTypedArray(), checked) { dialog, index ->
                dialog.dismiss()
                safe { selected(options[index]) }
            }.setNegativeButton(getString(R.string.cancel), null).show()
    }

    private fun scoring(s: TrainingService) {
        val position = screenPosition(s) ?: return
        check(s.twoPasses && s.position.ready(android.os.SystemClock.elapsedRealtime())) {
            getString(R.string.restore_the_physical_board_to_the_final)
        }
        val dead = mutableSetOf<Int>()
        val neutral = mutableSetOf<Int>()
        val feedback = TextView(this).apply {
            setTextColor(palette.warning)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        val fields = scorePanel(position.size, position.stones, position.rules, position.komi, position.captures, dead, neutral,
            getString(R.string.leave_the_physical_stones_in_place_while), feedback)
        val scroll = ScrollView(this).apply { addView(fields) }
        val dialog = AlertDialog.Builder(this).setTitle(getString(R.string.scoring, position.rules.title()))
            .setView(scroll)
            .setNegativeButton(getString(R.string.back), null).setPositiveButton(getString(R.string.confirm_score), null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            safe {
                val confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                if (!s.position.ready(android.os.SystemClock.elapsedRealtime())) {
                    feedback.text = getString(R.string.put_any_lifted_stones_back_and_remove)
                    feedback.visibility = View.VISIBLE
                    scroll.smoothScrollTo(0, 0)
                    return@safe
                }
                feedback.visibility = View.GONE
                confirm.isEnabled = false
                try {
                    s.finishScore(dead, neutral) { ok ->
                        if (ok) { dialog.dismiss(); go("Result") }
                        else {
                            confirm.isEnabled = true
                            feedback.text = s.notice.ifBlank { getString(R.string.the_score_could_not_be_saved_try) }
                            feedback.visibility = View.VISIBLE
                            scroll.smoothScrollTo(0, 0)
                        }
                    }
                } catch (e: Exception) { confirm.isEnabled = true; throw e }
            }
        }
    }

    private fun scorePanel(size: Int, stones: IntArray, rules: GameRules, komi: Double, captures: IntArray,
                           dead: MutableSet<Int>, neutral: MutableSet<Int>, context: String, feedback: TextView? = null): LinearLayout {
        val fields = column()
        if (context.isNotBlank()) text(context, fields)
        if (feedback != null) fields.addView(feedback)
        val board = GoBoardView(this).apply { this.size = size; expected = stones }
        fields.addView(board, LinearLayout.LayoutParams(-1, dp(275)))
        val totals = text("", fields)
        val territory = IntArray(stones.size)
        val territoryLabel = text("", fields)
        text(getString(R.string.tap_dead_groups_to_mark_them_tap), fields).textSize = 13f
        fun update() {
            val score = scorePosition(size, stones, rules, komi, captures, dead, neutral, territory)
            totals.text = getString(R.string.counted_score_black_white, formatPoints(score.black.total(score.rules)), formatPoints(score.white.total(score.rules)))
            territoryLabel.text = getString(R.string.territory_black_white, score.black.territory, score.white.territory)
            board.territory = territory
            board.marked = dead; board.neutral = neutral; board.invalidate()
        }
        board.onPoint = { point ->
            if (stones[point] != 0) {
                val group = stoneGroup(size, stones, point)
                if (point in dead) {
                    dead.removeAll(group)
                    neutral.clear()
                } else dead.addAll(group)
            } else {
                val working = stones.copyOf().also { copy -> dead.forEach { copy[it] = 0 } }
                val region = stoneGroup(size, working, point)
                if (region.any(neutral::contains)) neutral.removeAll(region) else neutral.addAll(region)
            }
            update()
        }
        update()
        return fields
    }

    internal fun scoreReview(game: StudyGame, position: StudyPosition, estimate: String?) {
        fun show(rules: GameRules) {
            val recorded = game.root["RE"].ifBlank { getString(R.string.none_recorded) }
            val fields = scorePanel(game.size, position.board, rules, game.komi, position.captures, mutableSetOf(), mutableSetOf(),
                getString(R.string.provisional_count_at_move_komi, position.count, formatPoints(game.komi)) +
                    getString(R.string.ai_estimated_score_original_recorded_result, estimate ?: getString(R.string.unavailable_at_this_position), recorded))
            AlertDialog.Builder(this).setTitle(getString(R.string.position_count, rules.title()))
                .setView(ScrollView(this).apply { addView(fields) }).setPositiveButton(getString(R.string.close), null).show()
        }
        val rules = runCatching { GameRules.read(game.rules.trim()) }.getOrNull()
        when {
            rules != null -> show(rules)
            game.rules.isBlank() -> AlertDialog.Builder(this).setTitle(getString(R.string.the_sgf_does_not_specify_rules))
                .setItems(GameRules.entries.map { it.title() }.toTypedArray()) { _, index -> show(GameRules.entries[index]) }
                .setNegativeButton(getString(R.string.cancel), null).show()
            else -> AlertDialog.Builder(this).setTitle(getString(R.string.position_count_unavailable))
                .setMessage(getString(R.string.izis_open_go_cannot_count_a_position, game.rules))
                .setPositiveButton(getString(R.string.close), null).show()
        }
    }

    private fun result(s: TrainingService) {
        val position = screenPosition(s) ?: return
        val result = position.result ?: return
        val winner = when { result.startsWith("B+") -> getString(R.string.black_wins); result.startsWith("W+") -> getString(R.string.white_wins)
            result == "0" -> getString(R.string.draw); else -> getString(R.string.no_result) }
        val margin = result.substringAfter('+', "").let { if (it == "R") getString(R.string.by_resignation) else if (it.isNotBlank()) getString(R.string.by_points, it) else "" }
        val heading = column().apply { background = shape(palette.jadeSurface, palette.jade) }
        body.addView(heading)
        space(heading, 16)
        text(winner, heading).apply { textSize = 33f; gravity = Gravity.CENTER; setTypeface(Typeface.DEFAULT, Typeface.BOLD) }
        if (margin.isNotEmpty()) text(margin, heading).apply { textSize = 20f; gravity = Gravity.CENTER; setTextColor(palette.jade) }
        text("${position.rules.title()} · ${position.size}×${position.size}", heading).gravity = Gravity.CENTER
        space(heading, 16)
        space(body, 16)
        fun line(label: String, black: String, white: String) {
            row().also { r ->
                for ((value, weight) in listOf(label to 2f, black to 1f, white to 1f)) {
                    r.addView(TextView(this).apply {
                        text = value; textSize = 15f; setTextColor(palette.text)
                        gravity = if (weight == 2f) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.END or Gravity.CENTER_VERTICAL
                        setPadding(dp(8), 0, dp(8), 0)
                    }, LinearLayout.LayoutParams(0, dp(42), weight))
                }
            }
        }
        line("", getString(R.string.black_detail), getString(R.string.white_detail))
        val score = position.score
        if (score != null) {
            val b = score.black; val w = score.white
            if (score.rules == GameRules.CHINESE) line(getString(R.string.living_stones), b.stones.toString(), w.stones.toString())
            line(getString(R.string.territory), b.territory.toString(), w.territory.toString())
            line(if (score.rules == GameRules.CHINESE) getString(R.string.captures_info_only) else getString(R.string.captured_in_play), b.captured.toString(), w.captured.toString())
            if (score.rules == GameRules.JAPANESE) line(getString(R.string.dead_at_scoring), b.dead.toString(), w.dead.toString())
            line(getString(R.string.komi_detail_detail), "—", formatPoints(w.komi))
            line(getString(R.string.final_score), formatPoints(b.total(score.rules)), formatPoints(w.total(score.rules)))
        } else {
            line(getString(R.string.captures), position.captures[1].toString(), position.captures[2].toString())
            line(getString(R.string.komi_detail_detail), "—", formatPoints(position.komi))
        }
        space(body, 12)
        fun review(report: Boolean) {
            val id = if (s.remoteGame) s.game?.id else s.desktop?.optString("game_id")
            val record = s.library.all().firstOrNull { it.legacy?.optString("id") == id } ?: error(getString(R.string.saved_record_unavailable))
            studyUi.openDetails(record)
            studyUi.openReview(s, record, report)
        }
        button(getString(R.string.game_performance)) { review(true) }
        row().also {
            rowButton(it, getString(R.string.review_game)) { review(false) }
            rowButton(it, getString(R.string.new_game_detail)) { newGame(s) }
        }
    }
    private fun exportFile(id: String) = java.io.File(filesDir, "export-$id.sgf")

    internal fun export(sgf: String) {
        check(exportId == null && !stagingExport) { getString(R.string.an_export_is_already_in_progress) }
        stagingExport = true
        val id = java.util.UUID.randomUUID().toString()
        val file = exportFile(id)
        studyUi.background({
            try {
                file.writeText(sgf)
            } catch (error: Exception) {
                file.delete()
                throw error
            }
            if (isDestroyed) file.delete()
        }) { result ->
            stagingExport = false
            safe {
                result.getOrThrow()
                exportId = id
                try {
                    startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/x-go-sgf").putExtra(Intent.EXTRA_TITLE, "izis-game.sgf"), 10)
                } catch (error: Exception) {
                    exportId = null
                    file.delete()
                    throw error
                }
            }
        }
    }
    @Deprecated("Platform document picker supports API 25")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 60 && resultCode == RESULT_OK) data?.data?.let(studyUi::importDocument)
        if (requestCode != 10) return
        val id = exportId
        exportId = null
        if (id == null) {
            if (resultCode == RESULT_OK) safe { error(getString(R.string.export_content_unavailable)) }
            return
        }
        val file = exportFile(id)
        if (resultCode != RESULT_OK) {
            file.delete()
            return
        }
        val uri = data?.data
        val resolver = contentResolver
        val app = applicationContext
        Thread {
            val result = runCatching {
                requireNotNull(uri) { getString(R.string.no_destination) }
                file.inputStream().use { input ->
                    requireNotNull(resolver.openOutputStream(uri, "wt")) { getString(R.string.cannot_write_destination) }
                        .use { input.copyTo(it) }
                }
            }
            file.delete()
            runOnUiThread {
                Toast.makeText(app, result.fold({ getString(R.string.sgf_exported) }, { getString(R.string.export_failed_try_again) }), Toast.LENGTH_LONG).show()
            }
        }.start()
    }
    private fun timestamp(ms: Long) = if (ms <= 0) getString(R.string.never) else DateFormat.getDateTimeInstance().format(Date(ms))
    private fun instruction(step: BoardInstruction): String {
        val color = getString(if (step.color == 1) R.string.black_stone else R.string.white_stone)
        return if (step.message == R.string.restore_stone) getString(step.message, color, step.point)
        else getString(step.message, step.point, color)
    }

    private fun refresh() {
        val s = service ?: return
        if (page == "Review") {
            studyUi.refresh(s)
            return
        }
        if (page in setOf("Study", "Library", "Games", "Library sources", "Historical Sources", "Game details")) return
        if (page == "Connections") {
            for ((view, status) in connectionSummaries) {
                val state = status.state
                view.text = when (state) {
                    ConnectionState.UNTESTED -> getString(R.string.ready_to_test)
                    ConnectionState.CONNECTED, ConnectionState.READY -> if (status === s.desktopStatus)
                        getString(R.string.connected_to) + (s.credentials.get("desktop")?.let(::JSONObject)?.optString("name", "computer") ?: "computer")
                        else getString(R.string.connected)
                    ConnectionState.NOT_CONFIGURED -> if (status === s.desktopStatus) getString(R.string.not_connected) else getString(R.string.account_required)
                    ConnectionState.AUTH_ERROR -> getString(R.string.connection_failed_check_account_or_pairing)
                    ConnectionState.DISCONNECTED -> if (status.message.isBlank()) getString(R.string.not_connected) else getString(R.string.connection_failed_retry)
                    else -> getString(state.label)
                }
                view.setTextColor(if (state in listOf(ConnectionState.CONNECTED, ConnectionState.READY)) palette.jade else palette.muted)
            }
            return
        }
        if (page == "Connection details") {
            statusView?.text = (providers(s).map { (_, name, status) ->
                val configured = getString(if (status.configured) R.string.configured else R.string.not_configured)
                listOf("$name · ${getString(status.state.label)}", "$configured · ${getString(status.network)}", status.message, status.quota)
                    .filter { it.isNotBlank() }.joinToString("\n")
            } + s.notice).filter { it.isNotBlank() }.joinToString("\n\n")
            return
        }
        val board = boardView ?: return
        val screen = screenPosition(s)
        val next = s.nextColor
        if (screen == null) {
            statusView?.text = s.notice.ifBlank { getString(R.string.start_or_continue_a_game_from_home) }
            detailsView?.text = getString(R.string.open_a_game_to_see_analysis)
            retryAnalysis?.isEnabled = false
            undoFromAnalysis?.isEnabled = false
            moveButtons.forEach { it.isEnabled = false }
            keepMove?.visibility = View.GONE
            teachingAlert?.visibility = View.GONE
            resultButton?.visibility = View.GONE
            return
        }
        board.size = screen.size
        board.expected = screen.stones
        board.physical = if (s.finishedGame || s.review || s.desktop?.optBoolean("review") == true) null else screen.physical
        val pending = if (board.physical != null && page == "Match") s.pendingMove(screen.size) else null
        board.pendingMove = pending
        board.lastMove = screen.lastMove
        board.captures = s.capturePoints(screen.size)
        val display = s.displayAnalysis
        val mode = s.visualization
        val physical = board.physical
        val captureCount = if (physical == null) 0 else board.captures.count { point ->
            point != pending?.point && physical[point] != 0 && screen.stones[point] == 0
        } + pending?.prisoners.orEmpty().count { point -> physical[point] == screen.stones[point] }
        if (page == "Match") {
            val ready = s.position.ready(android.os.SystemClock.elapsedRealtime())
            val humanTurn = next == (if (screen.human == 1) "B" else "W")
            val evaluating = !s.remoteGame && s.desktop?.optBoolean("teaching_evaluating") == true
            val pendingCorrection = pending?.takeUnless {
                s.position.matchesMove(if (next == "B") 1 else 2, screen.size, it.point, it.prisoners)
            }?.let { s.position.guidance(screen.size, move = it).firstOrNull()?.let(::instruction) }
            playerPanels.forEachIndexed { index, panel ->
                val color = index + 1
                val active = !s.finishedGame && !s.twoPasses && next == (if (color == 1) "B" else "W") &&
                    (color != screen.human || ready && !evaluating && !s.checkingPhysicalMove && s.notice.isBlank())
                updatePlayerPanel(panel, color, active, if (color == screen.human) getString(R.string.you) else screen.opponent,
                    getString(R.string.captures_detail, screen.captures[color]) + if (color == 2) getString(R.string.komi_detail_detail_detail, formatPoints(screen.komi)) else "")
            }
            val status = when {
                s.storageError -> s.notice.ifBlank { getString(R.string.free_storage_then_retry_saving) }
                s.finishedGame -> getString(R.string.game_finished)
                s.twoPasses && ready -> getString(R.string.both_players_passed_no_more_moves_select)
                s.twoPasses && physical == null -> getString(R.string.both_players_passed_waiting_for_the_board)
                screen.size < 19 && s.hardware.observed?.withIndex()?.any { (i, stone) ->
                    val inset = (19 - screen.size) / 2
                    stone != 0 && (i % 19 !in inset until inset + screen.size || i / 19 !in inset until inset + screen.size)
                } == true -> getString(R.string.remove_stones_outside_the_playing_area, screen.size, screen.size)
                physical == null -> getString(R.string.waiting_for_the_board)
                !pendingCorrection.isNullOrBlank() -> pendingCorrection
                captureCount > 0 -> if (captureCount == 1) getString(R.string.remove_one_capture) else getString(R.string.remove_capture, captureCount)
                evaluating -> getString(R.string.move_detected_katrain_is_evaluating_it_leave)
                s.notice.isNotBlank() -> listOfNotNull(s.notice,
                    s.position.guidance(screen.size, move = pending).firstOrNull()?.let(::instruction)?.takeIf(String::isNotBlank))
                    .distinct().joinToString("\n")
                s.checkingPhysicalMove -> if (s.remoteGame) getString(R.string.checking_your_move) else getString(R.string.the_desktop_companion_is_checking_your_move)
                s.position.differs() -> {
                    val humanColor = screen.human.takeIf {
                        !s.twoPasses && next == if (it == 1) "B" else "W"
                    }
                    val guidance = s.position.guidance(screen.size, humanColor, s.automaticMoves, pending)
                    val extra = guidance.count { it.message == R.string.extra_stone }
                    when {
                        extra > 1 -> getString(R.string.remove_marked_stones, extra)
                        !s.remoteGame && guidance.singleOrNull()?.message == R.string.checking_your_move -> getString(R.string.waiting_for_the_desktop_companion_to_verify)
                        else -> guidance.firstOrNull()?.let(::instruction).orEmpty()
                    }
                }
                s.twoPasses -> getString(R.string.both_players_passed_waiting_for_the_final)
                !humanTurn -> getString(R.string.ai_is_thinking_leave_the_stones_in)
                ready -> getString(R.string.your_turn_place, getString(if (screen.human == 1) R.string.black_stone else R.string.white_stone))
                else -> getString(R.string.waiting_for_the_board_to_settle)
            }
            statusView?.apply { showText(status); visibility = if (status.isEmpty()) View.INVISIBLE else View.VISIBLE }
            teachingAlert?.apply {
                showText(s.teachingMessage)
                visibility = if (text.isBlank() || s.desktop?.optBoolean("teaching_evaluating") == true) View.GONE else View.VISIBLE
            }
            keepMove?.visibility = if (s.canKeepTeachingMove) View.VISIBLE else View.GONE
            moveButtons.forEachIndexed { i, button ->
                button.isEnabled = !s.finishedGame && !s.review && !s.storageError &&
                    (i == 2 || ready && (i != 1 || !s.twoPasses && next == (if (screen.human == 1) "B" else "W")))
            }
            resultButton?.apply {
                showText(if (s.finishedGame) getString(R.string.game_result) else getString(R.string.score_game))
                visibility = if (s.finishedGame || s.twoPasses) View.VISIBLE else View.GONE
                isEnabled = s.finishedGame || ready
            }
        }

        val compatible = display != null && (page == "Analysis" || !s.position.differs())
        val moveArray = display?.optJSONArray("moveInfos") ?: s.suggestions
        val best = searchedMoves(s.suggestions ?: moveArray, screen.size, next, screen.stones).take(4)
        val bestPass = searchedMoves(moveArray, screen.size, next, screen.stones).firstOrNull { it.point == null }
            ?.takeIf { moveArray?.optJSONObject(0)?.optString("move")?.equals("pass", true) == true }
        val policy = if (compatible) policyCandidates(display!!, screen.size, screen.stones) else null
        val quality = searchedMoves(moveArray, screen.size, next, screen.stones)
        val ownership = if (compatible && mode == BoardAnalysis.OWNERSHIP)
            analysisMarks(BoardAnalysis.OWNERSHIP, display!!, screen.size, next, screen.stones) else null
        fun dot(point: Int, color: Int, rank: Int?, hollow: Boolean = false) = BoardDot(point, color or 0xff000000.toInt(), rank, hollow)
        board.dots = when {
            mode == BoardAnalysis.BEST && (compatible || s.suggestions != null) ->
                best.mapIndexedNotNull { index, move -> move.point?.let { dot(it, 0xa85245, index + 1) } }
            compatible && mode == BoardAnalysis.POLICY ->
                policy.orEmpty().mapIndexedNotNull { index, move ->
                    move.point?.let { dot(it, listOf(0x244c70, 0x365e84, 0x537799, 0x677a89)[index], index + 1) }
                }
            compatible && mode == BoardAnalysis.QUALITY ->
                quality.mapIndexedNotNull { index, move ->
                    val point = move.point ?: return@mapIndexedNotNull null
                    val loss = move.loss ?: return@mapIndexedNotNull null
                    val color = if (loss < 1) 0x36725c else if (loss < 3) 0x765b31 else 0x905449
                    dot(point, color, (index + 1).takeIf { index < 4 }, !move.independent || move.visits < 2)
                }
            page == "Match" && !s.remoteGame -> s.desktop?.optJSONArray("quality")?.let { values ->
                (0 until values.length()).mapNotNull { i ->
                    val mark = values.getJSONArray(i)
                    val point = mark.getInt(1) * screen.size + mark.getInt(0)
                    val loss = mark.getDouble(2)
                    if (screen.stones.getOrNull(point) !in 1..2) null else
                        dot(point, if (loss >= 6) 0xca3440 else if (loss >= 3) 0xe87519 else 0xd4a92d, null, true)
                }
            }.orEmpty()
            else -> emptyList()
        }
        board.analysisMarks = ownership.orEmpty()
        board.contentDescription = getString(R.string.by_go_board, screen.size, screen.size) + if (captureCount > 0) getString(R.string.prisoners_to_remove, captureCount) else ""
        board.invalidate()

        if (page != "Analysis") return
        val selected = if (s.showWinrate) "Winrate" else mode?.let { listOf("Best", "Policy", "Quality", "Ownership")[it.ordinal] }
        analysisTabs.forEach { (name, button) ->
            if (button.isSelected != (name == selected)) style(button, selected = name == selected)
        }
        val root = display?.optJSONObject("rootInfo")
        val black = root?.optDouble("winrate")?.takeIf { it in 0.0..1.0 }
        val rootLead = root?.optDouble("scoreLead")?.takeIf { it.isFinite() }?.let(::scoreLeadText)
        val moveNumber = if (s.remoteGame) s.game?.moves?.size ?: 0 else s.desktop?.optInt("depth") ?: 0
        val samples = s.winrateHistory.let { if (black == null) it else it + (moveNumber to black) }
        val currentWinrate = samples[moveNumber]
        winrateLabel?.showText(when {
            currentWinrate != null -> getString(R.string.winrate_black_white, pct(currentWinrate), pct(1 - currentWinrate)) +
                (rootLead?.let { "   ·   $it" } ?: "")
            s.waitingForAnalysis && s.analysisProblem == null -> getString(R.string.winrate_waiting_for_ai)
            else -> getString(R.string.winrate_no_estimate_at_move, moveNumber)
        })
        winrateGraph?.let { it.samples = samples; it.move = moveNumber; it.invalidate() }
        undoFromAnalysis?.isEnabled = moveNumber > 0 && !s.storageError &&
            s.position.ready(android.os.SystemClock.elapsedRealtime())
        retryAnalysis?.apply {
            showText(if (s.analysisProblem == null) getString(R.string.analyze_position) else getString(R.string.retry_analysis))
            visibility = if (display == null && (!s.waitingForAnalysis || s.analysisProblem != null)) View.VISIBLE else View.GONE
            isEnabled = true
        }
        analysisTitle?.showText(if (selected == "Winrate") getString(R.string.winrate) else mode?.label?.let(::getString) ?: getString(R.string.analysis_detail))
        fun name(point: Int?) = if (point == null) getString(R.string.pass) else "${"ABCDEFGHJKLMNOPQRST"[point % screen.size]}${point / screen.size + 1}"
        fun details(move: SearchedMove): String = listOfNotNull(
            move.score?.let(::scoreLeadText), move.winrate?.let { getString(R.string.black_detail_detail, pct(it)) }, getString(R.string.visits, move.visits),
            if (!move.independent) getString(R.string.symmetry_estimate) else null).joinToString(" · ")
        val info = when (selected) {
            "Winrate" -> if (black == null) analysisStatus(s, getString(R.string.winrate), display != null) else
                getString(R.string.move_estimated_lead, moveNumber, rootLead ?: getString(R.string.not_available))
            "Best" -> if (best.isEmpty()) analysisStatus(s, getString(R.string.best_moves), display != null) else
                best.mapIndexed { i, move -> "${i+1}   ${name(move.point)}    ${details(move)}" }.joinToString("\n") +
                (bestPass?.takeIf { pass -> best.none { it.point == pass.point } }?.let { getString(R.string.pass_detail) + details(it) } ?: "")
            "Policy" -> if (policy.isNullOrEmpty()) analysisStatus(s, getString(R.string.policy), display != null) else getString(R.string.before_search) +
                policy.mapIndexed { i, move ->
                    val rank = if (move.point == null) "" else "${i+1}   "
                    "$rank${name(move.point)}    ${pct(move.probability)}"
                }.joinToString("\n") + (quality.firstOrNull { it.point != null && it.point == analysisPoint }?.let {
                    getString(R.string.searched, name(it.point), details(it)) + (it.loss?.let { loss -> getString(R.string.pts_lost, "%.1f".format(loss)) } ?: "")
                } ?: "")
            "Quality" -> if (quality.none { it.loss != null }) {
                if (display == null) analysisStatus(s, getString(R.string.move_quality), false)
                else getString(R.string.no_searched_point_estimates_to_compare_try)
            } else {
                val move = quality.firstOrNull { it.point != null && it.point == analysisPoint } ?: quality.first { it.loss != null }
                getString(R.string.estimated_point_loss_root_visits, root?.optInt("visits") ?: 0) +
                    getString(R.string.green_pt_amber_pts_red_pts) +
                    (if (quality.count { it.independent && it.loss != null } < 2) getString(R.string.one_searched_move_try_a_deeper_analysis) else "") +
                    "${name(move.point)} · ${move.loss?.let { getString(R.string.f_pts_lost).format(it) } ?: getString(R.string.no_reliable_comparison)}\n" + details(move)
            }
            "Ownership" -> if (ownership == null) analysisStatus(s, getString(R.string.ownership_estimate), display != null) else {
                val blackOwned = ownership.count { it.rgb shr 16 and 255 == 0 }
                val whiteOwned = ownership.size - blackOwned
                getString(R.string.estimated_control_empty_intersections_black_white_uncertain, blackOwned, whiteOwned, screen.stones.count { it == 0 } - ownership.size) +
                    (rootLead?.let { getString(R.string.estimated_lead, it) } ?: "")
            }
            else -> if (s.notice.isNotBlank()) s.notice else getString(R.string.choose_an_analysis_view)
        }
        detailsView?.let { if (it.text.toString() != info) it.text = info }
        val blackOwned = ownership?.count { it.rgb shr 16 and 255 == 0 } ?: 0
        val total = screen.stones.count { it == 0 }.coerceAtLeast(1)
        if (selected == "Winrate" && black != null) balance(listOf(black to 0xff394f55.toInt(), (1-black) to 0xffe7eae3.toInt()))
        else if (selected == "Ownership" && ownership != null) balance(listOf(
            blackOwned.toDouble() / total to 0xff394f55.toInt(),
            (total - ownership.size).toDouble() / total to 0xff667377.toInt(),
            (ownership.size - blackOwned).toDouble() / total to 0xffe7eae3.toInt()))
        else balance(emptyList())
    }

    private fun pct(value: Double) = "%.1f%%".format(java.util.Locale.ROOT, 100 * value)

    private fun analysisStatus(s: TrainingService, name: String, loaded: Boolean): String = when {
        loaded -> getString(R.string.unavailable_for_this_position, name)
        s.analysisProblem != null -> s.analysisProblem!!
        s.waitingForAnalysis -> getString(R.string.waiting_for_ai, name.lowercase(java.util.Locale.ROOT))
        else -> getString(R.string.analyze_this_position_to_see, name.lowercase(java.util.Locale.ROOT))
    }

    private fun balance(parts: List<Pair<Double, Int>>) {
        val bar = analysisBar ?: return
        if (bar.tag == parts) return
        bar.tag = parts
        bar.removeAllViews()
        parts.filter { it.first > 0 }.forEach { (weight, color) ->
            bar.addView(View(this).apply { setBackgroundColor(color) }, LinearLayout.LayoutParams(0, dp(22), weight.toFloat()))
        }
        bar.visibility = if (parts.isEmpty()) View.GONE else View.VISIBLE
    }
    override fun onStart() { super.onStart(); visible = true; service?.visibility(true) }
    private fun backPage() {
        val destination = parentPage()
        if (page == "Review") studyUi.leave { go(destination) }
        else go(destination)
    }
    override fun onStop() {
        setupDialog?.dismiss()
        localDialog?.dismiss()
        visible = false
        if (!isChangingConfigurations) service?.visibility(false)
        super.onStop()
    }
    private fun handleBack() {
        when (page) {
            "Home" -> Unit
            else -> { backPage(); return }
        }
        AlertDialog.Builder(this).setTitle(getString(R.string.exit_izis_open_go_and_release_the))
            .setNegativeButton(getString(R.string.stay), null).setPositiveButton(getString(R.string.exit)) { _, _ -> finish() }.show()
    }
    override fun onDestroy() { studyUi.close(); service?.recoverComputer = null; service?.changed = null; if (isFinishing) startService(Intent(this, TrainingService::class.java).setAction("stop")); if (bound) unbindService(connection); super.onDestroy() }
}
