package cn.izis.izisbridge

import android.content.*
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.IBinder
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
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
    private var service: TrainingService? = null
    private var visible = false
    private var bound = false
    private var page = "Match"
    private lateinit var body: LinearLayout
    private var statusView: TextView? = null
    private var detailsView: TextView? = null
    private var teachingAlert: TextView? = null
    private var keepMove: Button? = null
    private var boardView: GoBoardView? = null
    private var exportSgf: String? = null
    private var libraryVersion = ""
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = (binder as TrainingService.LocalBinder).service
            service!!.changed = { refresh() }; service!!.visibility(visible); build()
        }
        override fun onServiceDisconnected(name: ComponentName) { service = null; build() }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        page = savedInstanceState?.getString("page") ?: "Match"
        exportSgf = savedInstanceState?.getString("export")
        val intent = Intent(this, TrainingService::class.java)
        ContextCompat.startForegroundService(this, intent)
        bound = bindService(intent, connection, Context.BIND_AUTO_CREATE)
        build()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); outState.putString("page", page); outState.putString("export", exportSgf)
    }
    private fun dp(v: Int) = (resources.displayMetrics.density * v).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(8)) }
    private fun text(value: String, parent: LinearLayout = body): TextView = TextView(this).apply {
        text = value; textSize = 16f; setPadding(0, dp(6), 0, dp(6)); parent.addView(this)
    }
    private fun button(label: String, parent: LinearLayout = body, action: () -> Unit) = Button(this).apply {
        text = label; minHeight = dp(48); setOnClickListener { safe(action) }; parent.addView(this)
    }
    private fun safe(action: () -> Unit) {
        try { action() } catch (e: Exception) {
            AlertDialog.Builder(this).setTitle("Izis").setMessage(e.message?.take(240) ?: "Action unavailable").setPositiveButton("OK", null).show()
        }
    }
    private fun build() {
        val root = column()
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            view.setPadding(dp(12) + bars.left, dp(8) + bars.top, dp(12) + bars.right, dp(8) + bars.bottom)
            insets
        }
        val nav = LinearLayout(this); root.addView(nav)
        for (name in listOf("Match", "Analysis", "Games", "Settings")) {
            nav.addView(Button(this).apply {
                text = name; textSize = 13f; minWidth = 0; setPadding(0, 0, 0, 0)
                setOnClickListener { page = name; build() }
            }, LinearLayout.LayoutParams(0, dp(50), 1f))
        }
        if (page == "Analysis") root.addView(Button(this).apply {
            text = "? Help — buttons and LED colors"; minHeight = dp(48); setOnClickListener { help() }
        })
        teachingAlert = null
        keepMove = null
        val s = service
        if (s != null && (page == "Match" || page == "Analysis")) {
            teachingAlert = text("", root).apply {
                visibility = View.GONE
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            keepMove = button("Keep my move", root) { s.keepTeachingMove() }.apply { visibility = View.GONE }
        }
        body = column()
        root.addView(ScrollView(this).apply { addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        statusView = null; detailsView = null; boardView = null
        if (s == null) { text("Starting Izis training…"); return }
        if (page != "Match") text("Izis · $page").textSize = 23f
        if (page == "Match") button("New Game") { newGame(s) }
        statusView = text("").apply { if (page == "Match" || page == "Analysis") { setLines(2); ellipsize = android.text.TextUtils.TruncateAt.END } }
        when (page) { "Settings" -> settings(s); "Games" -> library(s); else -> match(s) }
        refresh()
    }
    private fun settings(s: TrainingService) {
        button("Physical board help") { help() }
        body.addView(CheckBox(this).apply { text = "Submit stable human moves automatically"; isChecked = s.automaticMoves; setOnCheckedChangeListener { _, value -> s.setAutomaticMoves(value) } })
        button("Confirm physical move") { s.confirmPhysicalMove() }
        button("Retry save") { s.retrySave() }
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        text("Analysis behavior")
        val behavior = spinner(listOf("On demand", "After each move"), body)
        behavior.setSelection(if (s.afterEach) 1 else 0)
        text("Analysis depth")
        val depth = spinner(listOf("Fast · 64 visits", "Balanced · 160 visits", "Deep · 400 visits"), body)
        depth.setSelection(s.depth)
        onSelection(behavior) { s.setAnalysisOptions(depth.selectedItemPosition, it == 1) }
        onSelection(depth) { s.setAnalysisOptions(it, behavior.selectedItemPosition == 1) }
        text("Higher visits and after-each-move analysis can consume Read19 or Kifubara allowances substantially faster.")
        text("LED brightness")
        val brightness = spinner(listOf("Night", "Normal", "Daylight"), body)
        brightness.setSelection(prefs.getInt("brightness", 1).coerceIn(0, 2))
        onSelection(brightness, s::setBrightness)
        button("Configure Read19 credential") { credentialDialog(s) }
        button("Configure Kifubara · Experimental — Not tested") {
            val fields = column()
            text("Sign in at kifubara.app/katrain and copy your personal KataGo WSS URL. Smart Go stores the complete URL as a secret.", fields)
            val url = field("Personal WSS URL", fields, true)
            form("Kifubara · Experimental — Not tested", fields) { s.configureKifubara(url.text.toString()); url.text.clear() }
        }
        button("Configure local computer pairing") { desktopDialog(s) }
        button("Configure via phone") { phoneSetup(s) }
        button("Local setup instructions") {
            AlertDialog.Builder(this).setTitle("Local KataGo / KaTrain").setMessage(
                "On your computer, follow smart-go/README.md in IZIS-Open to install the desktop companion and KataGo. " +
                    "From smart-go/desktop run .venv/bin/python -m izis_katrain.launch --size 9 --control-port 8767. " +
                    "Open Android pairing on the computer for its connection details. Use Configure via phone on this board, or enter the details here."
            ).setPositiveButton("OK", null).show()
        }
        button("Discover local computer") {
            thread {
                val hosts = try { DesktopConnection.discover() } catch (_: Exception) { emptyList() }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (hosts.isEmpty()) AlertDialog.Builder(this).setMessage("No desktop discovered. Enable control port 8767, check the LAN, or enter the hostname manually.").setPositiveButton("OK", null).show()
                    else AlertDialog.Builder(this).setTitle("Select computer; verify its pairing fingerprint").setItems(hosts.toTypedArray()) { _, i -> desktopDialog(s, hosts[i]) }.show()
                }
            }
        }
        button("Disconnect to edit an active connection") { s.disconnect() }
        button("Test provider connection") {
            AlertDialog.Builder(this).setTitle("Test connection without analysis")
                .setItems(arrayOf("Local computer", "Read19", "Kifubara · Experimental — Not tested")) { _, i ->
                    safe { s.checkProvider(listOf("desktop", "cloud", "kifubara")[i]) }
                }.show()
        }
        button("Test analysis (uses a small amount of allowance)") { s.testAnalysis() }
        button("Refresh Read19 usage") { s.refreshUsage() }

    }
    private fun phoneSetup(s: TrainingService) {
        val manager = getSystemService(ConnectivityManager::class.java)
        val network = (listOfNotNull(manager.activeNetwork) + manager.allNetworks).distinct()
            .firstNotNullOfOrNull { candidate ->
                val caps = manager.getNetworkCapabilities(candidate)
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true &&
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) != true) null
                else manager.getLinkProperties(candidate)?.linkAddresses?.firstOrNull {
                    it.address is Inet4Address && it.address.isSiteLocalAddress && it.prefixLength in 1..32
                }
            } ?: error("Connect the IZIS board to local Wi-Fi or Ethernet first")
        val address = network.address as Inet4Address
        val saved = s.credentials.get("desktop")?.let { JSONObject(it) }
        val fields = if (saved == null) emptyMap() else
            listOf("host", "port", "fingerprint").associateWith { saved.optString(it) }
        val content = column()
        val message = text("Starting private setup…", content)
        val scroll = ScrollView(this).apply { addView(content) }
        val dialog = AlertDialog.Builder(this).setTitle("Configure via phone").setView(scroll)
            .setNegativeButton("Cancel", null).create()
        setupDialog = dialog
        val handler = Handler(Looper.getMainLooper())
        val expire = Runnable {
            if (setupDialog === dialog) {
                dialog.dismiss()
                Toast.makeText(this, "Phone setup expired", Toast.LENGTH_SHORT).show()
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
                    val (tls, fingerprint, cleanup) = phoneSetupTls(address.hostAddress!!)
                    try {
                        PhoneSetupServer(tls, address, network.prefixLength, fields, { provider, submitted ->
                            val apply = FutureTask {
                                if (setupDialog !== dialog) false
                                else runCatching { s.configureFromPhone(provider, submitted); true }.getOrDefault(false)
                            }
                            handler.post(apply)
                            try { apply.get(3, TimeUnit.SECONDS) }
                            catch (_: Exception) { apply.cancel(false); false }
                        }).use { server ->
                            val matrix = QRCodeWriter().encode(server.url, BarcodeFormat.QR_CODE, 400, 400)
                            val pixels = IntArray(400 * 400) { if (matrix[it % 400, it / 400]) Color.BLACK else Color.WHITE }
                            val qr = Bitmap.createBitmap(pixels, 400, 400, Bitmap.Config.ARGB_8888)
                            handler.post {
                                if (setupDialog !== dialog) server.close()
                                else {
                                    setupServer = server
                                    message.text = "Scan with your phone camera, or open this address on a computer on the same local network."
                                    content.addView(ImageView(this).apply {
                                        setImageBitmap(qr)
                                        contentDescription = "Phone setup QR code"
                                    }, LinearLayout.LayoutParams(-1, dp(230)))
                                    text("IP ${address.hostAddress}   ·   Port ${server.port}\n${server.url}", content)
                                        .setTextIsSelectable(true)
                                    text("Your browser may show a certificate warning. Compare its SHA-256 fingerprint with the value below before continuing. Use manual settings if your browser cannot show the fingerprint.", content)
                                    text(fingerprint, content).setTextIsSelectable(true)
                                    handler.postDelayed(expire, 300_000)
                                }
                            }
                            val savedOnPhone = server.serve()
                            handler.post {
                                if (setupDialog === dialog) {
                                    dialog.dismiss()
                                    Toast.makeText(this, if (savedOnPhone) "Configuration saved. Test the provider in Settings." else "Phone setup expired", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    } finally { cleanup() }
                } catch (_: Exception) {
                    handler.post {
                        if (setupDialog === dialog) message.text = "Could not start secure phone setup. Use manual configuration or reconnect the board to your local network and retry."
                    }
                }
            }
        }
    }

    private fun field(label: String, parent: LinearLayout, secret: Boolean = false, value: String = ""): EditText {
        text(label, parent)
        return EditText(this).apply {
            setSingleLine(true); setText(value); minHeight = dp(48)
            inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            if (android.os.Build.VERSION.SDK_INT >= 26) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            isSaveEnabled = !secret; parent.addView(this)
        }
    }
    private fun form(title: String, fields: LinearLayout, submit: () -> Unit) {
        val dialog = AlertDialog.Builder(this).setTitle(title).setView(ScrollView(this).apply { addView(fields) })
            .setNegativeButton("Cancel", null).setPositiveButton("Save", null).create()
        dialog.setOnShowListener { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { safe { submit(); dialog.dismiss(); refresh() } } }
        dialog.show(); dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    private fun credentialDialog(s: TrainingService) {
        val fields = column()
        text("Sign in at read19.com/en/developers and create an analysis key in your account console. Enter the kg_live_ key shown once. It permits analysis and usage checks. You can also use the account-generated KaTrain WSS URL, which supports analysis without usage checks. The separate private desktop pairing key comes from your own computer.", fields)
        val key = field("Read19 credential (hidden)", fields, true)
        form("Read19 credential", fields) { s.configureCloud(key.text.toString()); key.text.clear() }
    }
    private fun desktopDialog(s: TrainingService, discovered: String = "") {
        val fields = column()
        val saved = s.credentials.get("desktop")?.let { JSONObject(it) }
        val host = field("Computer IP / hostname", fields, value = discovered.ifEmpty { saved?.optString("host").orEmpty() })
        val port = field("TLS control port", fields, value = (saved?.optInt("port") ?: 8767).toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val pin = field("SHA-256 certificate fingerprint from desktop", fields, value = saved?.optString("fingerprint") ?: "")
        val token = field("Private pairing key (hidden)", fields, true)
        form("Pair with KaTrain", fields) {
            s.configureDesktop(JSONObject().put("host", host.text.toString().trim()).put("port", port.text.toString().toInt())
                .put("fingerprint", pin.text.toString().trim()).put("token", token.text.toString().trim().ifEmpty { saved?.getString("token") ?: "" }))
            token.text.clear()
        }
    }
    private fun help() {
            AlertDialog.Builder(this).setTitle("Physical board help")
                .setMessage("Dim green marks the board boundary and a missing black stone. White marks a missing white stone. Hold White for four red suggestions. Tap White for blue policy probability. Tap Black for searched move quality (green, yellow, red). Hold Black for estimated ownership (green Black, white White). Press again to hide. Heatmaps light selected empty points and the Analysis screen shows all available marks. Follow the screen for stone removal.")
                .setPositiveButton("OK", null).show()
    }
    private fun match(s: TrainingService) {
        boardView = GoBoardView(this)
        body.addView(boardView, LinearLayout.LayoutParams(-1, dp(minOf(resources.configuration.screenWidthDp - 48, (resources.configuration.screenHeightDp - 240).coerceAtLeast(240)))))
        if (page == "Match") {
            val row = LinearLayout(this); body.addView(row)
            for (label in listOf("Undo", "Pass", "Resign")) row.addView(Button(this).apply {
                text = label; minHeight = dp(48)
                setOnClickListener { safe {
                    when (label) {
                        "Pass" -> s.action("pass")
                        "Resign" -> resign(s)
                        else -> AlertDialog.Builder(this@MainActivity).setTitle("Undo this move?")
                            .setMessage("Return to the previous turn and reconcile the board.")
                            .setNegativeButton("Cancel", null).setPositiveButton(label) { _, _ -> safe { s.action("undo") } }.show()
                    }
                } }
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        detailsView = text("")
        button("Winrate / score estimate") { s.toggleWinrate() }
        if (page == "Analysis") {
            button("Analyze / retry current position") { s.analyzePosition() }
            for (mode in BoardAnalysis.values()) button(mode.label) { s.selectVisualization(mode) }
            button("Previous review move") { s.reviewStep(-1) }
            button("Next review move") { s.reviewStep(1) }

        } else {
            button("Score / end game") { scoring(s) }

        }
    }
    private fun resign(s: TrainingService) {
        val dialog = AlertDialog.Builder(this).setTitle("Resign this game?")
            .setMessage("Your opponent wins. The game will be saved.")
            .setNegativeButton("Cancel", null).setPositiveButton("Resign", null).show()
        val confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        fun failed(message: String) {
            dialog.setMessage(message.ifBlank { "Unable to confirm resignation. Check the connection and try again." })
            dialog.setCancelable(true); confirm.isEnabled = true; cancel.isEnabled = true
        }
        confirm.setOnClickListener {
            dialog.setMessage("Saving the result…")
            dialog.setCancelable(false); confirm.isEnabled = false; cancel.isEnabled = false
            try { s.action("resign") { ok -> if (ok) dialog.dismiss() else failed(s.notice) } }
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

    private fun newGame(s: TrainingService) {
        val fields = column().apply { isFocusableInTouchMode = true }
        val status = text("Clear the physical board before starting.", fields)
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        text("Opponent", fields)
        val program = spinner(listOf("KataGo", "KaTrain"), fields)
        program.setSelection(prefs.getInt("v04.program", 0))
        text("Engine provider", fields)
        val providers = listOf("desktop", "cloud", "kifubara")
        val provider = spinner(listOf("Local computer", "Read19", "Kifubara · Experimental — Not tested"), fields)
        provider.setSelection(providers.indexOf(s.profile).coerceAtLeast(0))
        text("Opponent strength", fields)
        val strength = spinner(listOf("Standard · 64 playing visits", "Reduced search · 16 playing visits"), fields)
        val availability = text("", fields)
        val rankFields = column().also(fields::addView)
        text("Opponent rank", rankFields)
        val presets = listOf("16k", "10k", "3k", "1d")
        val ranks = spinner(listOf("16 kyu", "10 kyu", "3 kyu", "1 dan", "Custom"), rankFields)
        ranks.setSelection(1)
        val customFields = column().also(rankFields::addView)
        val custom = field("Custom rank, e.g. 7k or 3d", customFields)
        val teaching = CheckBox(this).apply { text = "Teaching game"; fields.addView(this) }
        val teachingFields = column().also(fields::addView)
        val points = field("Mistake threshold (points)", teachingFields, value = prefs.getString("v04.threshold", "3.0") ?: "3.0")
            .apply { inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
        text("Board size", fields)
        val size = spinner(listOf("9 × 9", "13 × 13", "19 × 19"), fields)
        val sizes = listOf(9, 13, 19)
        size.setSelection(sizes.indexOf(prefs.getInt("${s.profile}.size", 9)).coerceAtLeast(0))
        text("Your color", fields)
        val color = spinner(listOf("Black", "White", "Random"), fields)
        val colors = listOf("B", "W", "random")
        color.setSelection(colors.indexOf(prefs.getString("${s.profile}.color", "W")).coerceAtLeast(0))
        val common = listOf("Standard · 64 playing visits", "Reduced search · 16 playing visits")
        var strengths = listOf("full", "limited")
        fun updateOptions() {
            val local = provider.selectedItemPosition == 0
            val katrain = program.selectedItemPosition == 1
            val newStrengths = listOf("full", "limited") + if (local) listOf("rank") else emptyList()
            if (newStrengths != strengths) {
                strengths = newStrengths
                strength.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
                    common + if ("rank" in strengths) listOf("Ranked opponent") else emptyList())
            }
            availability.text = when {
                katrain && !local -> "KaTrain game management needs the local companion. Choose Local computer or play KataGo."
                local -> ""
                else -> "This direct cloud connection offers unranked KataGo play."
            }
            availability.visibility = if (availability.text.isEmpty()) View.GONE else View.VISIBLE
            teaching.visibility = if (katrain && local) View.VISIBLE else View.GONE
            teachingFields.visibility = if (katrain && local && teaching.isChecked) View.VISIBLE else View.GONE
            rankFields.visibility = if (strengths.getOrNull(strength.selectedItemPosition) == "rank") View.VISIBLE else View.GONE
            customFields.visibility = if (ranks.selectedItemPosition == presets.size) View.VISIBLE else View.GONE
        }
        listOf(provider, program, strength, ranks).forEach { onSelection(it) { updateOptions() } }
        teaching.setOnCheckedChangeListener { _, _ -> updateOptions() }
        updateOptions()
        // A single content panel lets AppCompat reserve space for the action buttons.
        val scroll = ScrollView(this).apply { addView(fields) }
        val dialog = AlertDialog.Builder(this).setTitle("New Game")
            .setView(scroll).setNegativeButton("Cancel", null).setPositiveButton("Start", null).create()
        fun showStatus(message: String) {
            status.text = message
            fields.requestFocus()
            scroll.smoothScrollTo(0, 0)
        }
        dialog.setOnShowListener {
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            fields.requestFocus()
            val start = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            val cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            fun failed(message: String) {
                showStatus(message.ifBlank { "Unable to start. Check the provider and board." })
                dialog.setCancelable(true); start.isEnabled = true; cancel.isEnabled = true
            }
            start.setOnClickListener {
                try {
                    val katrain = program.selectedItemPosition == 1
                    val engine = providers[provider.selectedItemPosition]
                    require(!katrain || engine == "desktop") { "Choose Local computer for KaTrain games" }
                    val selected = strengths[strength.selectedItemPosition]
                    val rank = presets.getOrNull(ranks.selectedItemPosition) ?: custom.text.toString().trim().lowercase(java.util.Locale.ROOT)
                    if (selected == "rank") rankNumber(rank)
                    val teachingGame = katrain && teaching.isChecked
                    val threshold = if (teachingGame) points.text.toString().toDoubleOrNull()?.takeIf { it in 0.0..100.0 }
                        ?: error("Enter a mistake threshold from 0 to 100 points") else null
                    val options = JSONObject().put("program", if (katrain) "katrain" else "katago")
                        .put("strength", selected).put("rank", rank).put("threshold", threshold ?: JSONObject.NULL)
                    start.isEnabled = false; cancel.isEnabled = false; dialog.setCancelable(false)
                    showStatus("Connecting and checking fresh board sensors…")
                    s.startAgainst(engine, sizes[size.selectedItemPosition], colors[color.selectedItemPosition],
                        teachingGame, "ai:default", options) { ok ->
                        if (ok) {
                            prefs.edit().putInt("v04.program", program.selectedItemPosition)
                                .putString("v04.threshold", points.text.toString()).apply()
                            dialog.dismiss()
                        } else failed(s.notice)
                    }
                } catch (e: Exception) { failed(e.message.orEmpty()) }
            }
        }
        dialog.show()
    }
    private fun scoring(s: TrainingService) {
        val fields = column()
        val result = field("Agreed SGF result (B+3.5, W+R, 0 or Void)", fields)
        if (s.remoteGame) {
            val game = s.game ?: error("Start or resume a game")
            val dead = mutableSetOf<Int>()
            val scoreText = text("Area score with all stones alive, Black minus White: ${game.score()}", fields)
            val board = GoBoardView(this).apply { size = game.size; expected = game.board; physical = game.board; marked = dead }
            board.onPoint = { p ->
                if (game.board[p] != 0) {
                    val group = game.group(game.board, p)
                    if (p in dead) dead.removeAll(group) else dead.addAll(group)
                    val score = game.score(dead)
                    val proposed = if (score == 0.0) "0" else "${if (score > 0) "B" else "W"}+${kotlin.math.abs(score)}"
                    scoreText.text = "Chinese area score: $proposed"; result.setText(proposed); board.invalidate()
                }
            }
            fields.addView(board, LinearLayout.LayoutParams(-1, dp(280)))
            text("Tap groups to mark or unmark dead stones. Confirm only after agreeing life and death. Sensed stones remain unchanged.", fields)
        } else {
            text(s.displayAnalysis?.let(::winrateText) ?: "Run position analysis to see the estimated score.", fields)
        }
        form("Confirm scoring / end game", fields) { s.action("finish", result.text.toString().trim()) }
    }
    private fun library(s: TrainingService) {
        text("Autosaved after moves, passes, undo and results. Continue requires physical-board reconciliation.")
        if (s.profile == "desktop") button("Refresh desktop library") { s.desktopCommand("library") }
        val games = s.store.all()
        libraryVersion = games.joinToString { "${it.optString("id")}:${it.optLong("saved_at")}" }
        if (games.isEmpty()) text("No saved games yet")
        for (record in games) {
            val result = if (record.isNull("result")) "Unfinished" else record.optString("result", "Unfinished")
            button("${record.optString("provider", record.optString("profile"))} · ${record.optInt("size")}×${record.optInt("size")} · $result\n${timestamp(record.optLong("saved_at"))}") {
                AlertDialog.Builder(this).setTitle("Saved game").setItems(arrayOf("Continue unfinished game", "Review", "Export SGF")) { _, choice -> safe {
                    if (choice == 2) export(record.getString("sgf"))
                    else { s.openSaved(record, choice == 1); page = if (choice == 1) "Analysis" else "Match"; build() }
                } }.show()
            }
        }
    }
    private fun export(sgf: String) {
        exportSgf = sgf
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/x-go-sgf").putExtra(Intent.EXTRA_TITLE, "izis-game.sgf"), 10)
    }
    @Deprecated("Platform document picker supports API 25")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 10 && resultCode == RESULT_OK) safe {
            val uri = data?.data ?: error("No destination"); val sgf = exportSgf ?: error("Export content unavailable")
            contentResolver.openOutputStream(uri, "wt")?.use { it.write(sgf.toByteArray(Charsets.UTF_8)) } ?: error("Cannot write destination")
            exportSgf = null; Toast.makeText(this, "SGF exported", Toast.LENGTH_SHORT).show()
        }
    }
    private fun timestamp(ms: Long) = if (ms <= 0) "Never" else DateFormat.getDateTimeInstance().format(Date(ms))
    private fun refresh() {
        val s = service ?: return
        if (page == "Games" && s.store.all().joinToString { "${it.optString("id")}:${it.optLong("saved_at")}" } != libraryVersion) {
            build(); return
        }
        if (page == "Settings") {
            fun describe(name: String, st: ProfileStatus) = "$name — ${st.state.label}\nConfiguration: ${st.configuration}\nNetwork: ${st.network}\nAuthentication: ${st.authentication}\nAnalysis: ${st.analysis}\nLast successful check: ${timestamp(st.lastCheck)}\n${st.message}"
            statusView?.text = describe("Read19 Cloud", s.cloud.status) + "\n\nQuota:\n${s.cloud.status.quota}\nUsage timestamp: ${timestamp(s.cloud.usageTime)}\n\n" + describe("Local computer", s.desktopStatus) + "\n\n" + describe("Kifubara · Experimental — Not tested", s.kifubara.status) + "\n${s.notice}"
            return
        }
        statusView?.text = "${s.providerName} · ${if (s.remoteGame) s.remote.status.state.label else s.desktopStatus.state.label}\n${s.hardwareStatus}\n${s.notice}"
        if (page == "Match") statusView?.text = "${s.providerName} · ${if (if (s.remoteGame) s.remote.connected else s.desktopConnected) "Connected" else "Disconnected"} · ${if (s.hardware.observed != null) "Sensors connected" else "Waiting for sensors"}" + if (s.notice.isNotEmpty()) "\n${s.notice}" else ""
        if (page == "Analysis") statusView?.text = "${s.providerName} · ${s.hardwareStatus}\n${s.notice.ifEmpty { if (s.profile == "desktop") s.desktopStatus.state.label else s.remote.status.state.label }}"
        val board = boardView ?: return
        board.heatmap = s.review || s.desktop?.optBoolean("review") == true && !s.remoteGame
        val teachingMessage = s.teachingMessage
        val showingTeaching = teachingMessage.isNotBlank()
        teachingAlert?.apply {
            if (text.toString() != teachingMessage) text = teachingMessage
            visibility = if (showingTeaching) View.VISIBLE else View.GONE
        }
        keepMove?.visibility = if (showingTeaching && s.desktop?.optBoolean("teaching_evaluating") != true) View.VISIBLE else View.GONE
        keepMove?.isEnabled = s.canKeepTeachingMove
        if (s.remoteGame) {
            val g = s.game ?: run { detailsView?.text = "Choose Start Game to play."; return }
            board.size = g.size; board.expected = g.board; board.physical = s.sync.observed
            board.policy = s.analysis?.optJSONArray("policy"); board.candidates = s.suggestions ?: s.analysis?.optJSONArray("moveInfos")?.takeIf { s.review }
            detailsView?.text = "Move ${g.moves.size} · ${if (g.next == 1) "Black" else "White"} to play · You: ${if (g.human == 1) "Black" else "White"}\n${g.result ?: if (g.twoPasses) "Two passes — score the game" else "In progress"}\n${s.sync.status}\n${if (s.sync.observed == null) "No fresh physical position" else "Solid stones: physical board; outlines: required position"}\n${g.feedback}\n" +
                (if (g.teaching) "Experimental: score-loss retry; full KaTrain unavailable\n" else "") +
                if (s.review) candidateText(s.analysis?.optJSONArray("moveInfos")) else ""
        } else {
            val state = s.desktop ?: run { detailsView?.text = "Choose Start Game to play."; return }
            board.size = state.getJSONArray("board_size").getInt(0)
            fun stones(key: String) = IntArray(board.size * board.size).also { array ->
                val stones = state.optJSONArray(key) ?: return@also
                for (i in 0 until stones.length()) {
                    val stone = stones.getJSONArray(i); val x = stone.getInt(0); val y = stone.getInt(1)
                    if (x in 0 until board.size && y in 0 until board.size) array[y * board.size + x] = if (stone.getString(2) == "B") 1 else 2
                }
            }
            board.expected = stones("stones"); board.physical = if (state.optBoolean("physical_available")) stones("physical") else null
            board.policy = state.optJSONArray("policy"); board.candidates = s.suggestions ?: state.optJSONArray("candidate_details")?.takeIf { state.optBoolean("review") }
            detailsView?.text = "Move ${state.optInt("depth")} · ${state.optString("next_player")} to play\n${state.optString("status")}\nController: ${state.optString("controller")}\nResult: ${state.opt("result")}\nLast analysis: ${timestamp((state.optDouble("last_analysis", 0.0) * 1000).toLong())}" +
                if (state.optBoolean("review")) "\n${candidateText(state.optJSONArray("candidate_details"))}" else ""
        }
        if (s.finishedGame) { board.physical = board.expected; board.candidates = null }
        if (page == "Match") detailsView?.text = if (s.finishedGame) "Finished · ${if (s.remoteGame) s.game?.result else s.desktop?.optString("result")} — remove stones at leisure" else
            if (s.remoteGame) "Move ${s.game?.moves?.size ?: 0} · ${if (s.game?.next == 1) "Black" else "White"} to play" else "Move ${s.desktop?.optInt("depth") ?: 0} · ${s.desktop?.optString("next_player") ?: ""} to play"
        val marks = if (!s.position.differs()) s.marks(board.size, board.physical ?: board.expected) else null
        board.analysisMarks = marks.orEmpty()
        if (s.showWinrate) detailsView?.append("\n" + (s.displayAnalysis?.let(::winrateText)
            ?: s.desktop?.optString("analysis_issue")?.takeIf { it.isNotBlank() } ?: "Waiting for position analysis"))
        s.visualization?.let { mode ->
            val status = when {
                mode == BoardAnalysis.BEST && (s.suggestions?.length() ?: 0) > 0 -> ""
                s.displayAnalysis == null -> " · Waiting for position analysis"
                mode == BoardAnalysis.BEST -> " · No legal suggestions returned"
                marks == null -> " · Provider did not return this field"
                marks.isEmpty() -> " · No eligible points"
                else -> ""
            }
            detailsView?.append("\n${mode.label}$status")
        }
        if (!s.remoteGame) s.desktop?.optString("analysis_issue")?.takeIf { it.isNotBlank() }?.let { detailsView?.append("\n$it") }
        if (s.notice.isNotEmpty()) detailsView?.append("\n${s.notice}")
        if (s.hardwareStatus.contains("unconfirmed") || (!s.hardware.active && !s.hardware.released)) detailsView?.append("\n${s.hardwareStatus}")
        if (!s.finishedGame && s.desktop?.optBoolean("teaching_evaluating") != true) s.position.guidance(board.size).takeIf { it.isNotEmpty() }?.let { detailsView?.append("\n$it") }
        val region = (0 until board.size * board.size).map { BoardPosition.fullPoint(it, board.size) }.toSet()
        val outside = s.position.observed?.indices?.filter { it !in region && s.position.observed!![it] != 0 }.orEmpty()
        if (!s.finishedGame && outside.isNotEmpty()) detailsView?.append("\nRemove stones outside the playing region: " + outside.joinToString { "${"ABCDEFGHJKLMNOPQRST"[it % 19]}${it / 19 + 1}" })
        val stones = (board.physical ?: board.expected).toList().mapIndexedNotNull { p, color ->
            if (color == 0) null else "${if (color == 1) "Black" else "White"} ${"ABCDEFGHJKLMNOPQRST"[p % board.size]}${p / board.size + 1}"
        }.joinToString(", ")
        board.contentDescription = "${detailsView?.text}. Stones: $stones"; board.invalidate()
    }
    private fun candidateText(array: JSONArray?): String = if (array == null) "" else (0 until minOf(5, array.length())).joinToString("\n") {
        val c = array.getJSONObject(it); "${it + 1}. ${c.optString("move")} · score ${c.opt("scoreLead")} · variation ${c.optJSONArray("pv") ?: "unavailable"}"
    }
    override fun onStart() { super.onStart(); visible = true; service?.visibility(true) }
    override fun onStop() {
        setupDialog?.dismiss()
        visible = false; service?.visibility(false); super.onStop()
    }
    @Deprecated("API 25 board navigation")
    override fun onBackPressed() {
        AlertDialog.Builder(this).setTitle("Exit Smart Go and release the board?")
            .setNegativeButton("Stay", null).setPositiveButton("Exit") { _, _ -> finish() }.show()
    }
    override fun onDestroy() { service?.changed = null; if (isFinishing) startService(Intent(this, TrainingService::class.java).setAction("stop")); if (bound) unbindService(connection); super.onDestroy() }
}
