package cn.izis.izisbridge

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.max

internal enum class OpponentSpeed(val label: Int, val visits: Int, val seconds: Double) {
    VERY_FAST(R.string.very_fast, 16, 0.35), FAST(R.string.fast, 32, 0.75), BALANCED(R.string.balanced, 64, 2.0), DEEP(R.string.deep, 400, 8.0)
}

class TrainingService : Service() {
    private val localized get() = androidx.core.content.ContextCompat.getContextForLanguage(this)
    inner class LocalBinder : Binder() { val service: TrainingService get() = this@TrainingService }
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val studyIO = Executors.newSingleThreadExecutor()
    internal lateinit var library: StudyLibrary
        private set
    internal var studyReview: StudyReview? = null
        private set
    private var studyMove: ((Int) -> Unit)? = null

    internal fun reviewBoard(review: StudyReview?, move: ((Int) -> Unit)? = null) {
        studyMove = move
        val entering = studyReview !== review
        if (entering) {
            position.reset()
            stream = UUID.randomUUID().toString()
            sensorSequence = 0
            studyReview = review
        }
        hardware.studyGrid(review?.physical == true, entering && review?.entry?.source == LibrarySource.JOSEKIPEDIA)
        updateLights()
    }

    internal fun reviewQuery(query: JSONObject, completed: (Result<JSONObject>) -> Unit): () -> Unit {
        val client = desktopClient
        if (client == null) {
            handler.post { completed(Result.failure(IllegalStateException(localized.getString(R.string.configure_local_computer_pairing_first)))) }
            return {}
        }
        val cancelled = java.util.concurrent.atomic.AtomicBoolean()
        val job = UUID.randomUUID().toString()
        studyIO.execute {
            val result = runCatching {
                check(!cancelled.get())
                client.request(envelope("study_analyze").put("job", job).put("query", query))
                val deadline = SystemClock.elapsedRealtime() + 65_000
                var response: JSONObject? = null
                while (!cancelled.get() && SystemClock.elapsedRealtime() < deadline) {
                    val value = client.request(envelope("study_poll").put("job", job))
                    if (!value.optBoolean("pending")) { response = value; break }
                    Thread.sleep(300)
                }
                checkNotNull(response) { localized.getString(R.string.local_analysis_timed_out) }
                check(!response.has("error")) { response.getString("error") }
                val analysis = response.getJSONObject("result")
                analysis.optJSONArray("moveInfos")?.let { analysis.put("moveInfos", rankedMoves(it)) }
                analysis
            }
            if (cancelled.get() || result.isFailure) runCatching { client.request(envelope("study_cancel").put("job", job)) }
            handler.post { if (!cancelled.get()) completed(result) }
        }
        return { cancelled.set(true) }
    }

    internal fun reviewLocalCapabilities(completed: (Result<JSONObject>) -> Unit) {
        val client = desktopClient
        studyIO.execute {
            val result = runCatching {
                checkNotNull(client) { localized.getString(R.string.configure_local_computer_pairing_first) }
                client.request(envelope("study_capabilities"))
            }
            handler.post { completed(result) }
        }
    }
    lateinit var credentials: Credentials
        private set
    lateinit var store: GameStore
        private set
    lateinit var cloud: Read19Connection
        private set
    lateinit var kifubara: Read19Connection
        private set
    val remote: Read19Connection get() = if (profile == "kifubara") kifubara else cloud
    val remoteGame: Boolean get() = profile != "desktop"
    val providerName: String get() = when (profile) { "cloud" -> "Read19"; "kifubara" -> "Kifubara"; else -> localized.getString(R.string.local_computer_detail) }
    lateinit var hardware: BoardHardware
        private set
    val desktopStatus = ProfileStatus()
    var desktop: JSONObject? = null
        private set
    private var desktopClient: DesktopConnection? = null
    var desktopConnected = false
        private set
    private var desktopBusy = false
    private var newGamePending = false
    private var starting = false
    private var endingGame = false
    var suggestions: JSONArray? = null
        private set
    var visualization: BoardAnalysis? = null
        private set
    var showWinrate = false
        private set
    var depth = 0
        private set
    var afterEach = false
        private set
    val visits get() = listOf(64, 160, 400)[depth]
    private val playingVisits get() = game?.playingVisits ?: 64
    private val cache = object : LinkedHashMap<String, JSONObject>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JSONObject>?) = size > 32
    }
    private var playAnalysis: JSONObject? = null
    private var requestKey: String? = null
    private var completedPosition = false
    private var generalFailed = false
    private var analysisScreen = false
    private var analysisRequested = false
    private var markedMistake = ""
    val teachingMessage: String get() {
        val state = desktop?.takeIf { profile == "desktop" } ?: return ""
        val data = state.optJSONObject("teaching_feedback")
        val ui = localized
        return when (data?.optString("kind")) {
            "loss" -> buildList {
                add(ui.getString(R.string.teach_loss, data.optString("move"), data.optDouble("loss")))
                if (data.has("change")) add(ui.getString(R.string.teach_change, data.optDouble("change")))
                if (data.has("line")) add(ui.getString(R.string.teach_line, data.optString("line")))
                if (data.optBoolean("retry")) add(ui.getString(R.string.teach_retry))
            }.joinToString(" ")
            "none" -> ui.getString(R.string.teach_none)
            "restore" -> ui.getString(R.string.teach_restore)
            "retry" -> ui.getString(R.string.teach_again, data.optString("move"), data.optString("original"))
            "estimate" -> ui.getString(R.string.teach_estimate)
            "changed" -> ui.getString(R.string.teach_changed)
            else -> if (state.optBoolean("teaching_evaluating"))
                ui.getString(R.string.move_detected_katrain_is_evaluating_it_leave) else state.optString("teaching_message")
        }
    }
    val canKeepTeachingMove get() = profile == "desktop" && desktop?.optBoolean("teaching_keep_ready") == true
    val displayAnalysis: JSONObject? get() = if (remoteGame) analysis else
        desktop?.optJSONObject("position_analysis")?.takeIf { desktop?.optInt("analysis_visits") == visits }
    internal val winrateHistory get() = if (remoteGame) game?.winrates.orEmpty() else
        readWinrateHistory(desktop?.optJSONObject("winrate_history"))
    val analysisProblem: String? get() = when {
        remoteGame && !remote.connected -> localized.getString(R.string.connect_to_analyze, providerName)
        !remoteGame && !desktopConnected -> localized.getString(R.string.connect_local_computer_to_analyze)
        generalFailed -> localized.getString(R.string.analysis_unavailable_tap_retry_analysis)
        !remoteGame -> desktop?.optString("analysis_issue")?.takeIf { it.isNotBlank() }
            ?.let { localized.getString(R.string.analysis_unavailable_tap_retry_analysis) }
        else -> null
    }
    val waitingForAnalysis get() = (analysisRequested || visualization != null || showWinrate) && displayAnalysis == null
    fun analysisScreen(visible: Boolean) {
        if (visible && !analysisScreen) analysisRequested = true
        if (!visible) analysisRequested = false
        analysisScreen = visible
    }
    val nextColor get() = if (remoteGame) (if (game?.next == 1) "B" else "W") else desktop?.optString("next_player").orEmpty()
    fun setAnalysisOptions(depthIndex: Int, automatic: Boolean) {
        if (depth == depthIndex && afterEach == automatic) return
        if (depth != depthIndex) { analysis = null; generalFailed = false }
        depth = depthIndex; afterEach = automatic; suggestSent = false
        getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("depth", depth).putBoolean("afterEach", afterEach).apply()
        updateLights(); changed?.invoke()
    }
    fun setBrightness(index: Int) {
        hardware.brightness = listOf(3, 6, 8)[index]
        getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("brightness", index).apply()
        updateLights()
    }
    private fun analysisOptions(depthIndex: Int = depth) = JSONObject()
        .put("visits", listOf(64, 160, 400)[depthIndex]).put("after_each", afterEach)
    val gameInProgress get() = !review && !finishedGame && if (remoteGame) game != null else
        desktop?.optBoolean("review") != true && desktop?.optString("game_id") == getSharedPreferences("ui", MODE_PRIVATE).getString("currentGame", "__none")
    val twoPasses get() = if (remoteGame) game?.twoPasses == true else desktop?.optBoolean("two_passes") == true

    fun latestUnfinished(): JSONObject? {
        val current = getSharedPreferences("ui", MODE_PRIVATE).getString("currentGame", null)
        val games = store.all().filter {
            it.isNull("result") && ((it.optJSONArray("moves") ?: it.optJSONArray("path"))?.length() ?: 0) > 0 ||
                it.isNull("result") && it.optInt("handicap") > 1
        }
        return games.firstOrNull { it.optString("id") == current } ?: games.firstOrNull()
    }

    private fun rememberGame(id: String?) {
        if (!id.isNullOrEmpty()) getSharedPreferences("ui", MODE_PRIVATE).edit().putString("currentGame", id).apply()
    }

    private var resumePending = false

    fun resumeSaved(record: JSONObject, reviewing: Boolean = false, completed: (Boolean) -> Unit = {}) {
        val id = record.getString("id")
        if (!reviewing && gameInProgress && (remoteGame || desktopConnected) && id == (if (remoteGame) game?.id else desktop?.optString("game_id"))) {
            completed(true)
            return
        }
        check(!resumePending && !starting && !newGamePending) { localized.getString(R.string.wait_for_the_current_game_request) }
        resumePending = true
        val destination = if (record.optString("profile") == "desktop") "desktop" else record.optString("provider", "cloud")
        fun done(ok: Boolean) {
            resumePending = false
            if (ok) {
                record.optJSONObject("analysis_options")?.let { options ->
                    val index = listOf(64, 160, 400).indexOf(options.optInt("visits"))
                    if (index >= 0) setAnalysisOptions(index, options.optBoolean("after_each", afterEach))
                }
                if (!reviewing) {
                    rememberGame(id)
                    if (remoteGame) saveGame()
                }
            }
            completed(ok)
        }
        fun open() {
            try {
                if (profile != destination) selectProfile(destination)
                wantProvider = true
                if (destination != "desktop") {
                    openSaved(record, reviewing)
                    maintainOwnership()
                    done(true)
                    return
                }
                val deadline = SystemClock.elapsedRealtime() + 20_000
                val generation = desktopGeneration
                maintainOwnership()
                handler.post(object : Runnable {
                    override fun run() {
                        if (!foreground || desktopGeneration != generation || SystemClock.elapsedRealtime() >= deadline) {
                            notice = localized.getString(R.string.connect_the_computer_to_open_this_game); changed?.invoke(); done(false); return
                        }
                        if (!desktopConnected || desktopBusy) { handler.postDelayed(this, 100); return }
                        if (!reviewing && gameInProgress && desktop?.optString("game_id") == id) {
                            desktopMoveInFlight = null
                            done(true)
                            return
                        }
                        desktopCommand(if (reviewing) "review" else "resume", JSONObject().put("saved_id", id)) { ok ->
                            if (ok) { stream = UUID.randomUUID().toString(); sensorSequence = 0 }
                            if (ok) desktopMoveInFlight = null
                            done(ok)
                        }
                    }
                })
            } catch (e: Exception) {
                notice = e.message ?: localized.getString(R.string.unable_to_open_this_game)
                changed?.invoke()
                done(false)
            }
        }
        if (profile == destination) open() else disconnect { open() }
    }

    val finishedGame: Boolean get() = if (remoteGame) game?.result != null else desktop?.optString("result").let { it != null && it.isNotEmpty() && it != "null" }
    private fun clearSuggestions() { suggestions = null; visualization = null; showWinrate = false; suggestSent = false }
    var automaticMoves = true
        private set
    fun setAutomaticMoves(value: Boolean) {
        automaticMoves = value
        getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("automaticMoves", value).apply()
    }
    private var desktopGeneration = 0
    private var savedDesktopRecord = ""
    private var clientId = ""
    var profile = "desktop"
        private set
    var game: GoGame? = null
        private set
    var analysis: JSONObject? = null
        private set
    var hardwareStatus = "Disconnected — Service development build"
        private set
    var notice = ""
        private set
    var storageError = false
        private set
    var review = false
        private set
    private var reviewSource: JSONObject? = null
    private var reviewIndex = 0
    val sync = PhysicalSync()
    val position = PhysicalPosition()
    private var stream = UUID.randomUUID().toString()
    private var sensorSequence = 0

    var changed: (() -> Unit)? = null
    private var queryId: String? = null
    private var queryRevision = 0
    private var revision = 0
    private var failedRevision = -1
    private var priorAnalysis: JSONObject? = null
    private var suggestSent = false
    private var runningGame = false
    private var foreground = false
    private var releasing = false
    private var wantProvider = false
    private var boardAttempted = false
    internal var recoverComputer: (() -> Unit)? = null
    private var reconnectAt = 0L
    private var stopping = false
    fun visibility(visible: Boolean) {
        if (foreground == visible) return
        hardware.diagnostic("foreground=$visible")
        if (visible) exitRequested = false
        foreground = visible
        if (visible) { boardAttempted = false; maintainOwnership() }
        else {
            val resume = wantProvider
            disconnect()
            wantProvider = resume
        }
    }
    private fun maintainOwnership() {
        if (!foreground || releasing) return
        if (!boardAttempted && hardware.released) {
            boardAttempted = true
            startBoard()
        }
        if (!wantProvider || starting || desktopBusy || SystemClock.elapsedRealtime() < reconnectAt) return
        if (profile == "desktop" && !desktopConnected || remoteGame && !remote.connected && remote.status.state != ConnectionState.CONNECTING) {
            reconnectAt = SystemClock.elapsedRealtime() + 5000
            if (profile == "desktop" && gameInProgress && !resumePending && recoverComputer != null) {
                wantProvider = false
                recoverComputer?.invoke()
                return
            }
            try { connect() } catch (e: IllegalStateException) { wantProvider = false; notice = e.message ?: localized.getString(R.string.provider_unavailable) }
        }
    }
    private var exitRequested = false
    fun requestExit() {
        visibility(false)
        exitRequested = true
        hardware.stop()
    }
    private var pollTicks = 0
    private val heartbeat = object : Runnable {
        override fun run() {
            if (stopping) return
            if (exitRequested && hardware.released && !releasing) { stopSelf(); return }
            maintainOwnership()
            remote.checkTimeout()
            if ((remoteGame && !remote.connected) || (profile == "desktop" && !desktopConnected)) clearSuggestions()
            publishSuggestions()
            updateLights()
            changed?.invoke()
            sync.fresh(SystemClock.elapsedRealtime())
            if (desktopConnected && !desktopBusy && !resumePending && !newGamePending && !endingGame && (pollTicks % 2 == 0 || position.differs())) {
                val board = hardware.observed
                if (studyReview == null && hardware.active && board != null) desktopCommand("observe", JSONObject()
                    .put("physical", JSONArray(board.toList())).put("stream", stream).put("sequence", ++sensorSequence).put("analysis_options", analysisOptions()))
                else desktopCommand("status")
            }
            if (studyReview == null && remoteGame && runningGame) {
                if (profile == "cloud" && pollTicks % 120 == 0) cloud.refreshUsage()
                advanceCloud()
            }
            pollTicks++
            handler.postDelayed(this, 1000)
        }
    }
    override fun onCreate() {
        super.onCreate()
        credentials = Credentials(this); store = GameStore(this); library = StudyLibrary(this, store)
        cloud = Read19Connection({ localized.getString(it) }, { handler.post { persistUsage(); changed?.invoke() } }, { id, result -> handler.post { analysisFinished(id, result) } })
        kifubara = Read19Connection({ localized.getString(it) }, { handler.post { changed?.invoke() } }, { id, result -> handler.post { analysisFinished(id, result) } }, true)
        hardware = BoardHardware(this, { value -> handler.post { hardwareStatus = value; changed?.invoke() } },
            { board -> handler.post { physical(board) } }, analyze = { mode -> handler.post { selectVisualization(mode) } })
        try {
            clientId = credentials.get("client") ?: UUID.randomUUID().toString().also { credentials.put("client", it) }
            credentials.get("cloud")?.let { cloud.configure(it) }
            credentials.get("kifubara")?.let { kifubara.configure(it) }
            credentials.get("desktop")?.let { configureDesktop(JSONObject(it), false) }
        } catch (_: Exception) { notice = localized.getString(R.string.secure_storage_unavailable_replace_credentials_no_secrets) }
        val prefs = getSharedPreferences("ui", MODE_PRIVATE)
        profile = prefs.getString("profile", "desktop") ?: "desktop"
        depth = prefs.getInt("depth", 0).coerceIn(0, 2)
        afterEach = prefs.getBoolean("afterEach", false)
        hardware.brightness = listOf(3, 6, 8)[prefs.getInt("brightness", 1).coerceIn(0, 2)]
        automaticMoves = prefs.getBoolean("automaticMoves", true)
        cloud.status.lastCheck = prefs.getLong("cloudCheck", 0)
        desktopStatus.lastCheck = prefs.getLong("desktopCheck", 0)
        prefs.getString("usage", null)?.let {
            try {
                cloud.lastUsage = JSONObject(it); cloud.usageTime = prefs.getLong("usageTime", 0)
                cloud.status.quota = usageText({ localized.getString(it) }, cloud.lastUsage!!) + localized.getString(R.string.last_successful_value_retained)
            } catch (_: Exception) {}
        }
        updateNotification()
        handler.post(heartbeat)
    }

    internal fun updateNotification() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("board", localized.getString(R.string.izis_open_go_board_connection), NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, TrainingService::class.java).setAction("stop"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, NotificationCompat.Builder(this, "board").setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.app_name)).setContentText(localized.getString(R.string.tap_to_return_stop_releases_board_access))
            .setContentIntent(open).setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel, localized.getString(R.string.stop), stop).build())
    }
    override fun onBind(intent: Intent?): IBinder = LocalBinder()
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") requestExit()
        return START_NOT_STICKY
    }
    private fun persistUsage() {
        if (!::cloud.isInitialized) return
        if (!remote.connected && remoteGame) clearSuggestions()
        if (remote.connected && remoteGame) getSharedPreferences("ui", MODE_PRIVATE).edit().putString("successfulProfile", profile).apply()
        getSharedPreferences("ui", MODE_PRIVATE).edit().putLong("cloudCheck", cloud.status.lastCheck)
            .putLong("desktopCheck", desktopStatus.lastCheck).apply()
        cloud.lastUsage?.let { value ->
            getSharedPreferences("ui", MODE_PRIVATE).edit().putString("usage", value.toString()).putLong("usageTime", cloud.usageTime).apply()
        }
    }
    fun selectProfile(value: String) {
        require(value in listOf("cloud", "desktop", "kifubara"))
        check(!desktopConnected && !cloud.connected && !kifubara.connected && !desktopBusy) { localized.getString(R.string.disconnect_before_changing_profile) }
        cloud.disconnect(); kifubara.disconnect()
        if (profile != value) { game = null; analysis = null; playAnalysis = null; clearSuggestions() }
        profile = value
        getSharedPreferences("ui", MODE_PRIVATE).edit().putString("profile", value).apply()
        runningGame = false; changed?.invoke()
    }
    fun configureCloud(value: String) {
        check(!cloud.connected) { localized.getString(R.string.disconnect_before_replacing_credentials) }
        val valid = validateCloudCredential(value)
        credentials.put("cloud", valid); cloud.configure(valid); cache.clear()
        getSharedPreferences("ui", MODE_PRIVATE).edit().remove("usage").remove("usageTime").remove("cloudCheck").apply()
        changed?.invoke()
    }
    fun configureKifubara(value: String) {
        check(!kifubara.connected) { localized.getString(R.string.disconnect_before_replacing_credentials) }
        val valid = validateKifubaraUrl(value)
        credentials.put("kifubara", valid); kifubara.configure(valid); cache.clear()
    }
    internal fun configureFromPhone(provider: String, fields: Map<String, String>) {
        if (provider == "cloud" || provider == "kifubara") {
            fields["computer"]?.let { fingerprint ->
                val desktop = JSONObject(requireNotNull(credentials.get("desktop")))
                require(fingerprint.matches(Regex("[a-f0-9]{64}")) && fingerprint.equals(desktop.getString("fingerprint").replace(":", ""), ignoreCase = true))
            }
            require(credentials.get(provider) == null || fields["replace"] == "yes")
        }
        when (provider) {
            "desktop" -> configureDesktop(phoneDesktopPairing(fields, credentials.get("desktop")?.let { JSONObject(it) }))
            "cloud" -> configureCloud(fields.getValue("credential"))
            "kifubara" -> configureKifubara(fields.getValue("credential"))
            else -> error(localized.getString(R.string.unknown_provider))
        }
    }

    fun checkProvider(value: String) {
        check(profile == value || !desktopConnected && !remote.connected && !starting) { localized.getString(R.string.disconnect_the_current_provider_first) }
        if (profile != value) selectProfile(value)
        checkConnection()
    }
    fun forgetDesktop() {
        check(!desktopConnected && !desktopBusy && !gameInProgress) { localized.getString(R.string.close_the_game_and_disconnect_first) }
        credentials.remove("desktop")
        desktopClient = null
        desktopStatus.apply { state = ConnectionState.NOT_CONFIGURED; configured = false; message = ""; lastCheck = 0 }
        changed?.invoke()
    }

    fun configureDesktop(value: JSONObject, save: Boolean = true) {
        check(!desktopConnected && !desktopBusy) { localized.getString(R.string.disconnect_before_replacing_pairing) }
        val connection = DesktopConnection(value.getString("host"), value.getInt("port"), value.getString("fingerprint"), value.getString("token"))
        if (save) credentials.put("desktop", value.toString())
        desktopClient = connection
        desktopStatus.apply { state = ConnectionState.UNTESTED; configured = true; message = ""; lastCheck = 0 }
        changed?.invoke()
    }
    fun connect() {
        wantProvider = true
        if (remoteGame) {
            runningGame = !starting && game != null && !review && !storageError && game?.result == null
            failedRevision = -1; generalFailed = false
            remote.connect(); remote.refreshUsage(true)
        }
        else desktopCommand("acquire")
    }
    fun checkConnection() {
        if (remoteGame) { remote.connect(); remote.refreshUsage(true) }
        else desktopCommand("status")
    }
    fun testAnalysis() {
        if (profile == "desktop") desktopCommand("test_analysis")
        else {
            check(queryId == null) { localized.getString(R.string.wait_for_the_current_analysis) }
            queryRevision = -1
            queryId = remote.analyze(GoGame(9).query(2))
        }
    }
    fun refreshUsage() { cloud.refreshUsage(true) }
    fun startBoard() {
        check(!hardware.active) { localized.getString(R.string.board_already_active) }

        
        sync.reset(); position.reset(); stream = UUID.randomUUID().toString(); sensorSequence = 0
        hardware.start(if (remoteGame) game?.size ?: 19 else desktop?.optJSONArray("board_size")?.optInt(0) ?: 19,
            false)

    }
    fun disconnect(done: () -> Unit = {}) {
        releasing = true; wantProvider = false; desktopMoveInFlight = null; hardware.stop(); position.reset(); sync.reset()
        clearSuggestions(); starting = false
        runningGame = false; cloud.disconnect(); kifubara.disconnect(); queryId = null
        desktopGeneration++
        desktopConnected = false
        val releaseDesktop = profile == "desktop" && desktopClient != null && (desktop != null || desktopBusy)
        io.execute {
            if (releaseDesktop) {
                try { desktopClient?.request(envelope("release")) } catch (_: Exception) {}
            }
            handler.post {
                releasing = false
                sync.reset(); desktopStatus.state = if (desktopClient == null) ConnectionState.NOT_CONFIGURED else ConnectionState.DISCONNECTED
                desktopStatus.network = R.string.disconnected; desktopBusy = false
                changed?.invoke(); done()
            }
        }
    }
    fun closeGame(done: () -> Unit) {
        check(!storageError && !newGamePending && !starting && !endingGame && !resumePending &&
            !desktopBusy && !checkingPhysicalMove) { localized.getString(R.string.wait_for_the_move_or_save_to) }
        if (remoteGame && !review && game != null) {
            saveGame()
            check(!storageError) { notice }
        }
        disconnect {
            game = null; desktop = null; review = false; reviewSource = null; analysis = null
            analysisRequested = false
            done()
        }
    }

    fun isOpen(record: JSONObject): Boolean = record.optString("id") ==
        (if (remoteGame) game?.id else desktop?.optString("game_id"))

    fun deleteSaved(record: JSONObject, completed: (Boolean) -> Unit) {
        check(!isOpen(record)) { localized.getString(R.string.close_this_game_before_deleting_it) }
        if (record.optString("profile") == "desktop") {
            desktopCommand("delete_game", JSONObject().put("saved_id", record.getString("id"))) { ok ->
                val deleted = ok && runCatching { store.delete(record) }.onFailure { notice = it.message.orEmpty() }.isSuccess
                completed(deleted)
            }
        } else { store.delete(record); completed(true) }
    }
    internal fun envelope(op: String): JSONObject = JSONObject().put("op", op).put("id", UUID.randomUUID().toString()).put("client", clientId)
    internal fun setOpponentSpeed(speed: OpponentSpeed, completed: (Boolean) -> Unit) {
        val generation = desktopGeneration
        val id = desktop?.optString("game_id")
        val deadline = SystemClock.elapsedRealtime() + 5000
        fun send() {
            if (generation != desktopGeneration || id != desktop?.optString("game_id") || !gameInProgress) {
                completed(false)
                return
            }
            // Let an in-flight sensor poll finish before sending the setting.
            if (desktopBusy && SystemClock.elapsedRealtime() < deadline) handler.postDelayed(::send, 100)
            else desktopCommand("opponent_speed", JSONObject().put("preset", speed.name), completed)
        }
        send()
    }

    fun desktopCommand(op: String, extra: JSONObject = JSONObject(), completed: ((Boolean) -> Unit)? = null) {
        if (releasing || !foreground) { completed?.invoke(false); return }
        if (op !in listOf("status", "acquire", "library", "delete_game") && (!desktopConnected || desktop?.has("controller_epoch") != true)) {
            notice = localized.getString(R.string.connect_izis_open_companion_first); changed?.invoke(); completed?.invoke(false); return
        }
        val connection = desktopClient ?: run { notice = localized.getString(R.string.configure_desktop_pairing_first); changed?.invoke(); completed?.invoke(false); return }
        if (desktopBusy) { notice = localized.getString(R.string.desktop_request_in_progress); changed?.invoke(); completed?.invoke(false); return }
        desktopBusy = true
        val sentAt = SystemClock.elapsedRealtime()
        val version = desktopGeneration
        val request = envelope(op)
        desktop?.let { request.put("revision", it.optInt("revision")).put("game_id", it.optString("game_id")).put("controller_epoch", it.optString("controller_epoch")) }
        extra.keys().forEach { request.put(it, extra.get(it)) }
        if (op in listOf("acquire", "status") && !desktopConnected) desktopStatus.state = ConnectionState.CONNECTING
        changed?.invoke()
        io.execute {
            try {
                val result = connection.request(request)
                handler.post {
                    if (version != desktopGeneration) { notice = localized.getString(R.string.request_interrupted_reconnect_to_reconcile_its_outcome); completed?.invoke(false); return@post }
                    try {
                        if (op == "delete_game") {
                            check(result.optBoolean("deleted"))
                        } else if (op == "library") {
                            val games = result.getJSONArray("games")
                            for (i in 0 until games.length()) store.save(games.getJSONObject(i), "desktop", imported = true)
                        } else {
                            if (result.optInt("protocol") != 1) throw UnsupportedOperationException()
                            val record = result.getJSONObject("record")
                            val encoded = record.toString()
                            if (encoded != savedDesktopRecord) {
                                store.save(record, "desktop")
                                savedDesktopRecord = encoded
                            }
                            check(result.has("controller_epoch")) { localized.getString(R.string.use_izis_open_companion) }
                            if (desktop?.optInt("revision") != result.optInt("revision") ||
                                desktop?.optBoolean("review") != result.optBoolean("review")) analysisPositionChanged()
                            if (op == "acquire") {
                                position.reset(); stream = UUID.randomUUID().toString(); sensorSequence = 0
                            }
                            if (desktopConnected && result.optString("controller") != "touchscreen") {
                                desktopConnected = false; position.reset()
                                notice = localized.getString(R.string.computer_control_lost_reconnecting_to_reconcile_the)
                            }
                            val previous = desktop
                            desktop = result
                            if (op == "physical_proposal") stage("desktop verification",
                                "delayMs=${SystemClock.elapsedRealtime() - sentAt} accepted=${result.optJSONObject("proposal")?.optBoolean("accepted")}")
                            val teaching = result.optBoolean("teaching_evaluating")
                            if ((previous?.optBoolean("teaching_evaluating") == true) != teaching)
                                stage(if (teaching) "teaching started" else "teaching completed")
                            if ((op == "observe" || op == "physical_proposal") && previous != null &&
                                previous.optString("game_id") == result.optString("game_id") &&
                                previous.optInt("depth") + 1 == result.optInt("depth")) {
                                val player = previous.optJSONObject("record")?.optJSONObject("players")
                                    ?.optJSONObject(previous.optString("next_player"))?.optString("player_type")
                                stage(if (player == "player:ai") "opponent move received" else "human move accepted",
                                    "depth=${result.optInt("depth")}")
                            }
                            val mistake = result.optString("teaching_message").takeIf { result.optBoolean("teaching_mistake") }.orEmpty()
                            if (mistake.isNotEmpty() && mistake != markedMistake) {
                                runCatching {
                                    val tone = android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 85)
                                    handler.postDelayed({ tone.release() }, 650)
                                    if (!tone.startTone(android.media.ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 450)) {
                                        android.util.Log.w("SmartGo", "Teaching alert tone did not start")
                                    }
                                }
                            }
                            markedMistake = mistake
                            val full = IntArray(361)
                            val size = result.getJSONArray("board_size").getInt(0)
                            val stones = result.getJSONArray("stones")
                            for (i in 0 until stones.length()) {
                                val stone = stones.getJSONArray(i)
                                full[BoardPosition.fullPoint(stone.getInt(1) * size + stone.getInt(0), size)] = if (stone.getString(2) == "B") 1 else 2
                            }
                            val opponentPoint = if ((op == "observe" || op == "opponent_speed") && previous != null &&
                                previous.optString("controller_epoch") == result.optString("controller_epoch") &&
                                previous.optString("game_id") == result.optString("game_id") &&
                                previous.optInt("depth") + 1 == result.optInt("depth") &&
                                previous.optJSONObject("record")?.optJSONObject("players")
                                    ?.optJSONObject(previous.optString("next_player"))?.optString("player_type") == "player:ai") {
                                movePoint(result.optString("move"), size)?.let { BoardPosition.fullPoint(it, size) }
                            } else null
                            position.accept(full, result.getString("controller_epoch") + result.getString("game_id") + ":" + result.getInt("revision"), opponentPoint)
                            if (op != "acquire") position.observe(hardware.observed, SystemClock.elapsedRealtime())
                            if (op == "physical_proposal") desktopMoveInFlight = null
                            updateLights()
                            desktopStatus.apply {
                                state = if (result.optString("analysis") == "ready") ConnectionState.READY else ConnectionState.CONNECTED
                                network = R.string.computer_reachable; authentication = localized.getString(R.string.paired_and_authenticated)
                                analysis = localized.getString(R.string.katrain_katago_available_test,
                                    localized.getString(if (result.optBoolean("katrain")) R.string.engine_ready else R.string.engine_missing),
                                    localized.getString(if (result.optBoolean("engine")) R.string.engine_ready else R.string.engine_missing),
                                    result.optString("analysis"), result.optString("test_analysis"))
                                message = result.optString("status"); lastCheck = System.currentTimeMillis()
                            }
                            if (op == "acquire") { desktopConnected = true; getSharedPreferences("ui", MODE_PRIVATE).edit().putString("successfulProfile", "desktop").apply() }
                        }
                        notice = result.optJSONObject("proposal")?.let {
                            if (it.optBoolean("accepted")) "" else {
                                val reason = when (it.optString("code")) {
                                    "stale_game" -> R.string.stale_game
                                    "wrong_turn" -> R.string.wrong_turn
                                    "invalid_move" -> R.string.invalid_move
                                    "incomplete_board" -> R.string.incomplete_board
                                    "wrong_stones" -> R.string.wrong_stones
                                    "unstable_board" -> R.string.unstable_board
                                    "retry_placement" -> R.string.retry_placement
                                    "illegal_placement" -> R.string.illegal_placement
                                    else -> null
                                }
                                reason?.let(localized::getString)
                                    ?: it.optString("reason", localized.getString(R.string.move_rejected_restore_the_accepted_position))
                            }
                        } ?: ""
                        storageError = false
                    } catch (_: UnsupportedOperationException) {
                        desktopStatus.state = ConnectionState.UNSUPPORTED
                        notice = localized.getString(R.string.unsupported_desktop_protocol_update_the_desktop_integration)
                        desktopStatus.message = notice
                        storageError = true
                    } catch (_: Exception) {
                        notice = localized.getString(R.string.unable_to_validate_or_save_desktop_state)
                        storageError = true
                    }
                    desktopBusy = false; persistUsage(); changed?.invoke(); completed?.invoke(!storageError)
                    if (op == "observe" && foreground) autoSubmit()
                }
            } catch (e: Exception) {
                handler.post {
                    if (version != desktopGeneration) { notice = localized.getString(R.string.request_interrupted_reconnect_to_reconcile_its_outcome); completed?.invoke(false); return@post }
                    desktopBusy = false
                    if (op in listOf("new", "analyze", "delete_game", "library", "finish", "opponent_speed") && e is DesktopCommandRejected) {
                        if (op == "analyze") generalFailed = true
                        notice = if (op == "finish" && e.message.orEmpty().contains("physical position must match"))
                            localized.getString(R.string.the_computer_is_still_syncing_the_board) else e.message.orEmpty()
                        changed?.invoke(); completed?.invoke(false); return@post
                    }
                    position.reset(); clearSuggestions(); reconnectAt = SystemClock.elapsedRealtime() + 2500
                    desktopConnected = false // Reacquire authoritative state before any further mutation.
                    val message = e.message.orEmpty()
                    desktopStatus.state = when {
                        e is DesktopAuthenticationRejected -> ConnectionState.AUTH_ERROR
                        e is javax.net.ssl.SSLException -> ConnectionState.AUTH_ERROR
                        e is java.io.IOException -> ConnectionState.DISCONNECTED
                        else -> ConnectionState.BUSY
                    }
                    notice = when (e) {
                        is DesktopAuthenticationRejected -> localized.getString(R.string.status_auth)
                        is javax.net.ssl.SSLException -> localized.getString(R.string.computer_identity_changed_check_your_computer_before)
                        is java.io.IOException -> if (op in listOf("new", "physical_proposal", "resign", "finish")) localized.getString(R.string.request_outcome_unknown_reconnect_to_reconcile_before) else localized.getString(R.string.computer_unreachable_saved_game_retained_check_the)
                        else -> message.take(200)
                    }
                    desktopStatus.message = notice; changed?.invoke(); completed?.invoke(false)
                    if (wantProvider && !starting && !resumePending && gameInProgress && recoverComputer != null &&
                        (e is java.io.IOException || desktopStatus.state == ConnectionState.AUTH_ERROR)) {
                        wantProvider = false
                        recoverComputer?.invoke()
                    }
                }
            }
        }
    }
    fun startAgainst(opponent: String, size: Int, color: String, teaching: Boolean, difficulty: String,
        options: JSONObject = JSONObject(), analysisDepth: Int = depth, completed: (Boolean) -> Unit) {
        fun start() {
            if (!foreground) { completed(false); return }
            if (profile != opponent) selectProfile(opponent)
            startGame(size, color, teaching, difficulty, options, analysisDepth, completed)
        }
        if (profile != opponent) disconnect { start() } else start()
    }
    fun startGame(size: Int, color: String, teaching: Boolean, difficulty: String,
        options: JSONObject = JSONObject(), analysisDepth: Int = depth, completed: (Boolean) -> Unit) {
        check(!starting && !newGamePending && !endingGame && !resumePending) { localized.getString(R.string.wait_for_the_current_game_request_to) }
        check(!storageError) { localized.getString(R.string.restore_storage_first) }
        if (profile == "desktop" && desktopClient == null || remoteGame && !remote.status.configured && !remote.connected) {
            notice = if (profile == "desktop") localized.getString(R.string.set_up_local_computer_pairing_in_connections) else localized.getString(R.string.set_up_credentials_in_connections, providerName)
            completed(false); return
        }
        wantProvider = true; starting = true
        val deadline = SystemClock.elapsedRealtime() + 30000
        val generation = desktopGeneration
        var attemptedBoard = false
        fun fail(message: String) { starting = false; notice = message; changed?.invoke(); completed(false) }
        try { if (profile == "desktop" && !desktopConnected || remoteGame && !remote.connected) connect() }
        catch (e: Exception) { fail(e.message ?: localized.getString(R.string.connection_failed)); return }
        handler.post(object : Runnable {
            override fun run() {
                if (!starting || generation != desktopGeneration || SystemClock.elapsedRealtime() > deadline) {
                    fail(if (profile == "desktop" && !desktopConnected)
                        localized.getString(R.string.local_computer_unreachable_start_the_companion_and)
                    else localized.getString(R.string.start_timed_out_check_the_connection_and)); return
                }
                val connected = if (profile == "desktop") desktopConnected else remote.connected
                if (profile == "desktop" && !connected && !desktopBusy && desktopStatus.state != ConnectionState.CONNECTING) {
                    fail(if (desktopStatus.state == ConnectionState.DISCONNECTED)
                        localized.getString(R.string.local_computer_unreachable_start_the_companion_and)
                    else notice.ifBlank { localized.getString(R.string.check_local_computer_pairing_in_connections) })
                    return
                }
                if (!connected || desktopBusy) { handler.postDelayed(this, 100); return }
                try {
                    if (!hardware.active) {
                        if (!hardware.released) { handler.postDelayed(this, 100); return }
                        if (attemptedBoard) { fail(localized.getString(R.string.board_unavailable, hardwareStatus)); return }
                        attemptedBoard = true
                        startBoard()
                    }
                    val observed = hardware.observed
                    if (observed == null) {
                        notice = localized.getString(R.string.waiting_for_fresh_board_sensors); changed?.invoke(); handler.postDelayed(this, 100); return
                    }
                    if (observed.any { it != 0 }) { fail(localized.getString(R.string.remove_all_stones_from_the_board_then)); return }
                    if (profile == "desktop" && (desktop?.optBoolean("observation_stable") != true ||
                        desktop?.optJSONArray("physical")?.length() != 0)) {
                        handler.postDelayed(this, 100); return
                    }
                    starting = false
                    newGame(size, color, teaching, difficulty, options = options, analysisDepth = analysisDepth) { ok ->
                        if (ok) { stream = UUID.randomUUID().toString(); sensorSequence = 0 }
                        completed(ok)
                    }
                } catch (e: Exception) { fail(e.message ?: localized.getString(R.string.startup_failed)) }
            }
        })
    }
    fun keepTeachingMove() {
        check(canKeepTeachingMove) { localized.getString(R.string.restore_the_flagged_placement_first) }
        check(position.stable(SystemClock.elapsedRealtime())) { localized.getString(R.string.wait_for_a_stable_placement) }
        desktopCommand("keep_move", JSONObject().put("physical", JSONArray(position.observed!!.toList())))
    }

    fun requestSuggestions() = selectVisualization(BoardAnalysis.BEST)

    fun selectVisualization(mode: BoardAnalysis) {
        if (studyReview != null) return
        if (visualization == mode) { clearSuggestions(); updateLights(); changed?.invoke(); return }
        val reviewing = review || desktop?.optBoolean("review") == true
        if (!reviewing && (!analysisScreen && (finishedGame || !hardware.active || position.differs() || hardware.observed == null))) return
        visualization = mode
        showWinrate = false
        suggestions = null
        generalFailed = false
        if (profile == "desktop" && desktop?.optBoolean("smartgo_active") != true && mode != BoardAnalysis.BEST) {
            notice = localized.getString(R.string.update_the_desktop_companion_and_start_a)
        } else notice = ""
        publishSuggestions()
        updateLights()
        changed?.invoke()
    }

    fun toggleWinrate() {
        if (showWinrate) { showWinrate = false; changed?.invoke(); return }
        check(analysisScreen || review || desktop?.optBoolean("review") == true || !finishedGame && !position.differs()) {
            localized.getString(R.string.match_the_physical_board_before_requesting_analysis)
        }
        clearSuggestions(); showWinrate = true; generalFailed = false
        publishSuggestions(); updateLights(); changed?.invoke()
    }

    fun marks(size: Int, board: IntArray): List<AnalysisMark>? {
        val mode = visualization ?: return null
        if (mode == BoardAnalysis.BEST) return null
        return displayAnalysis?.let { analysisMarks(mode, it, size, nextColor, board) }
    }

    private fun publishSuggestions() {
        if (visualization == null && !showWinrate && !analysisRequested) return
        val result = displayAnalysis
        if (result == null) {
            if (remoteGame) {
                if ((review || finishedGame) && remote.connected && !generalFailed) {
                    try { requestGameAnalysis(false) } catch (_: Exception) { generalFailed = true }
                } else advanceCloud()
            } else if (desktopConnected && !desktopBusy && !suggestSent && !generalFailed) {
                val modern = desktop?.optBoolean("smartgo_active") == true
                if (!modern && visualization != BoardAnalysis.BEST) return
                if (modern || desktop?.optBoolean("current_analysis_complete") != true) {
                    suggestSent = true
                    desktopCommand(if (modern) "analyze" else "suggest", if (modern) analysisOptions() else JSONObject()) {
                        if (!it) generalFailed = true
                    }
                }
            }
        }
        if (visualization != BoardAnalysis.BEST) return
        val candidates = result?.optJSONArray("moveInfos") ?: if (profile == "desktop" && desktop?.optBoolean("current_analysis_complete") == true)
            desktop?.optJSONArray("candidate_details") else null
        suggestions = candidates?.let { source -> JSONArray().also { out ->
            for (i in 0 until source.length()) {
                val candidate = source.optJSONObject(i) ?: continue
                if (candidate.optString("move").lowercase() in listOf("", "pass", "resign")) continue
                if (remoteGame) {
                    val g = game ?: break
                    try { g.after(g.point(candidate.getString("move"))) } catch (_: IllegalArgumentException) { continue }
                }
                out.put(candidate); if (out.length() == 4) break
            }
        } }
    }
    /** Full-grid points for the numbered timer candidates. */
    fun suggestionPreview(): IntArray {
        val pattern = IntArray(361)
        if (position.differs() || finishedGame || review || visualization != BoardAnalysis.BEST) return pattern
        val size = if (remoteGame) game?.size ?: return pattern else desktop?.optJSONArray("board_size")?.optInt(0) ?: return pattern
        val occupied = hardware.observed ?: return pattern
        val candidates = suggestions ?: return pattern
        for (i in 0 until candidates.length()) {
            val move = candidates.getJSONObject(i).optString("move")
            val x = "ABCDEFGHJKLMNOPQRST".indexOf(move.firstOrNull() ?: ' ')
            val y = (move.drop(1).toIntOrNull() ?: 0) - 1
            if (x !in 0 until size || y !in 0 until size) continue
            val point = BoardPosition.fullPoint(y * size + x, size)
            if (occupied[point] == 0) pattern[point] = 0x080000
        }
        return pattern
    }
    fun newGame(size: Int, color: String, teaching: Boolean, difficulty: String,
        options: JSONObject = JSONObject(), analysisDepth: Int = depth, completed: (Boolean) -> Unit = {}) {
        check(!starting && !newGamePending) { localized.getString(R.string.new_game_already_pending) }
        fun finished(ok: Boolean) {
            newGamePending = false
            if (ok) {
                notice = ""
                rememberGame(if (remoteGame) game?.id else desktop?.optString("game_id"))
                setAnalysisOptions(analysisDepth, afterEach)
            }
            if (ok) getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("$profile.size", size).putString("$profile.color", color).putBoolean("$profile.teaching", teaching).putString("$profile.difficulty", difficulty).apply()
            completed(ok)
        }
        if (profile == "desktop") {
            check(!storageError)
            check(desktopConnected) { localized.getString(R.string.connect_the_computer_first) }
            check(options.length() == 0 || desktop?.optJSONObject("capabilities")?.optBoolean("smartgo_v04") == true) {
                localized.getString(R.string.update_izis_open_companion_for_opponent_options)
            }
            check(!options.has("rules") || desktop?.optJSONObject("capabilities")?.optBoolean("smartgo_v05") == true) {
                localized.getString(R.string.update_izis_open_companion_for_custom_rules)
            }
            val style = options.optString("strength")
            val capabilities = desktop?.optJSONObject("capabilities")
            if (style in opponentStyles && style.isNotBlank()) {
                check(style !in listOf("human", "pro") || capabilities?.optBoolean("human_model") == true) {
                    localized.getString(R.string.install_the_optional_human_sl_model_using)
                }
                val styles = capabilities?.optJSONArray("styles")
                check(style == "human" || styles != null && (0 until styles.length()).any { styles.optString(it) == style }) {
                    localized.getString(R.string.update_the_desktop_companion_to_use, localized.getString(opponentStyles.getValue(style)))
                }
            }
            check(options.optString("teaching") !in listOf("feedback", "review") ||
                desktop?.optJSONObject("capabilities")?.optBoolean("teaching_modes") == true) {
                localized.getString(R.string.update_the_desktop_companion_before_using_this)
            }
            check(options.optInt("handicap") == 0 || desktop?.optJSONObject("capabilities")?.optBoolean("fixed_handicap") == true) {
                localized.getString(R.string.update_the_desktop_companion_before_playing_handicap)
            }
            newGamePending = true
            val generation = desktopGeneration
            val until = SystemClock.elapsedRealtime() + 15000
            val send = object : Runnable {
                override fun run() {
                    if (generation != desktopGeneration || !desktopConnected || SystemClock.elapsedRealtime() > until) {
                        notice = localized.getString(R.string.new_game_not_sent_reconnect_and_try); finished(false); return
                    }
                    if (desktopBusy) { handler.postDelayed(this, 100); return }
                    val legacyFast = options.length() == 0 && getSharedPreferences("ui", MODE_PRIVATE).getBoolean("fastTesting", false)
                    desktopCommand("new", JSONObject().put("size", size).put("color", color)
                        .put("handicap", options.optInt("handicap"))
                        .put("mode", if (teaching) "teaching" else "normal").put("difficulty", difficulty)
                        .put("smartgo", options).put("analysis_options", analysisOptions(analysisDepth))
                        .put("engine_profile", if (legacyFast) "fast" else "full").apply {
                            if (options.has("rules")) put("rules", options.getString("rules")).put("komi", options.getDouble("komi"))
                        }, ::finished)
                }
            }
            handler.post(send)
            return
        }
        check(!hardware.active || hardware.observed?.all { it == 0 } == true) { localized.getString(R.string.remove_all_stones_from_the_board_before) }
        check(!storageError) { localized.getString(R.string.restore_storage_before_starting_a_new_game) }
        check(difficulty == "ai:default" && (!teaching || options.length() == 0) && options.optString("strength", "full") in listOf("full", "limited")) { localized.getString(R.string.this_provider_supports_full_strength_katago_games) }
        val human = when (color) { "B" -> 1; "W" -> 2; "random" -> if (java.security.SecureRandom().nextBoolean()) 1 else 2; else -> error(localized.getString(R.string.invalid_color)) }
        position.reset()
        val rules = GameRules.read(options.optString("rules", "chinese"))
        val komi = options.optDouble("komi", rules.defaultKomi)
        require(komi in -100.0..100.0) { localized.getString(R.string.choose_a_valid_komi) }
        setAnalysisOptions(analysisDepth, afterEach)
        game = GoGame(size, human, teaching, komi, rules).apply { provider = profile; playingVisits = if (options.optString("strength") == "limited") 16 else 64 }; review = false; reviewSource = null
        runningGame = true; positionChanged(completedMove = false)
        sync.reset()
        cloud.refreshUsage(); finished(!storageError)
    }
    fun openSaved(record: JSONObject, reviewing: Boolean) {
        if (record.getString("profile") == "desktop") {
            check(profile == "desktop") { localized.getString(R.string.select_the_desktop_profile_to_resume_or) }
            desktopCommand(if (reviewing) "review" else "resume", JSONObject().put("saved_id", record.getString("id")))
            return
        }
        check(profile == record.optString("provider", "cloud")) { localized.getString(R.string.select_the_saved_game_provider_in_settings) }
        check(game == null || finishedGame || !hardware.active || sync.fresh(SystemClock.elapsedRealtime())) { localized.getString(R.string.resolve_physical_correction_first) }
        val restored = GoGame.restore(record)
        check(reviewing || restored.result == null) { localized.getString(R.string.finished_game_use_review) }
        game = restored; review = reviewing; reviewSource = if (reviewing) record else null
        priorAnalysis = null
        reviewIndex = restored.moves.size; runningGame = !reviewing; positionChanged(save = false)
        sync.reset()
        if (reviewing && hardware.active) { hardware.stop(); boardAttempted = true }
        if (!reviewing) boardAttempted = hardware.active
        cloud.refreshUsage()
    }
    fun reviewStep(delta: Int) {
        if (profile == "desktop") { desktopCommand(if (delta < 0) "previous" else "next"); return }
        val source = reviewSource ?: return
        check(!hardware.active || sync.fresh(SystemClock.elapsedRealtime())) { localized.getString(R.string.correct_the_physical_board_before_navigating) }
        val restored = GoGame.restore(source)
        reviewIndex = (reviewIndex + delta).coerceIn(0, restored.moves.size)
        restored.undo(restored.moves.size - reviewIndex)
        game = restored; positionChanged(false); sync.reset()
    }
    fun analyzePosition() {
        generalFailed = false
        analysisRequested = true
        if (profile == "desktop") {
            suggestSent = false
            publishSuggestions()
        } else { failedRevision = -1; generalFailed = false; requestGameAnalysis(false) }
    }
    private fun analysisPositionChanged() {
        if (analysisScreen) { suggestions = null; suggestSent = false }
        else clearSuggestions()
        analysisRequested = false
        generalFailed = false
    }
    private fun positionChanged(save: Boolean = true, completedMove: Boolean = false, opponentMove: Int? = null) {
        analysisPositionChanged()
        revision++; analysis = null; playAnalysis = null; suggestSent = false; failedRevision = -1; generalFailed = false
        completedPosition = completedMove
        sync.reset()
        if (save) saveGame()
        acceptGamePosition(opponentMove); updateLights()
        changed?.invoke()
    }
    private fun saveGame() {
        val current = game ?: return
        try { store.save(current.json().put("analysis_options", analysisOptions()), "cloud"); storageError = false }
        catch (_: Exception) { storageError = true; runningGame = false; notice = localized.getString(R.string.autosave_failed_free_storage_game_remains_in) }
    }
    fun retrySave() {
        check(remoteGame && !review && game != null) { localized.getString(R.string.open_the_active_standalone_game_to_retry) }
        saveGame(); if (!storageError) runningGame = true; changed?.invoke()
    }
    fun finishScore(dead: Set<Int>, neutral: Set<Int>, completed: (Boolean) -> Unit) {
        check(twoPasses && position.ready(SystemClock.elapsedRealtime())) { localized.getString(R.string.restore_the_physical_board_to_the_final_detail) }
        if (remoteGame) {
            check(!review && !storageError)
            game!!.finish(dead, neutral)
            positionChanged()
            completed(!storageError)
        } else {
            val size = desktop!!.getJSONArray("board_size").getInt(0)
            fun coordinates(points: Set<Int>) = JSONArray(points.map { listOf(it % size, it / size) })
            action("finish", score = JSONObject().put("dead", coordinates(dead)).put("neutral", coordinates(neutral)), completed = completed)
        }
    }

    fun action(op: String, result: String? = null, score: JSONObject? = null, toMove: Int? = null,
        completed: ((Boolean) -> Unit)? = null) {
        check(!finishedGame) { localized.getString(R.string.finished_game_start_a_new_game_or) }
        val ending = op == "resign" || op == "finish"
        check(!endingGame) { localized.getString(R.string.waiting_for_the_game_result_to_be) }
        if (profile == "desktop") {
            check(!storageError) { localized.getString(R.string.storage_unavailable) }
            val extra = score ?: JSONObject().apply {
                if (result != null) put("result", result)
                if (op == "undo" && toMove != null) put("to_depth", toMove)
            }
            if (!ending) { desktopCommand(op, extra, completed); return }
            endingGame = true
            val generation = desktopGeneration
            val deadline = SystemClock.elapsedRealtime() + 10_000
            fun finished(ok: Boolean) { endingGame = false; completed?.invoke(ok); changed?.invoke() }
            handler.post(object : Runnable {
                override fun run() {
                    if (generation != desktopGeneration || SystemClock.elapsedRealtime() > deadline) {
                        notice = localized.getString(R.string.the_game_result_was_not_sent_reconnect)
                        finished(false); return
                    }
                    if (desktopBusy) { handler.postDelayed(this, 100); return }
                    desktopCommand(op, extra, ::finished)
                }
            })
            return
        }
        val current = game ?: error(localized.getString(R.string.start_or_resume_a_game))
        check(!review && !storageError) { localized.getString(R.string.open_an_active_game_with_working_storage) }
        check(ending || sync.fresh(SystemClock.elapsedRealtime())) { localized.getString(R.string.resolve_physical_correction_before_changing_the_game) }
        when (op) {
            "pass" -> { check(current.next == current.human) { localized.getString(R.string.wait_for_the_engine_turn) }; priorAnalysis = analysis; current.play(null) }
            "undo" -> {
                if (toMove != null) require(toMove in 0 until current.moves.size) { localized.getString(R.string.choose_an_earlier_move) }
                current.undo(if (toMove != null) current.moves.size - toMove
                    else if (current.moves.lastOrNull()?.color != current.human && current.moves.size > 1) 2 else 1)
            }
            "resign" -> current.result = "${if (current.human == 1) "W" else "B"}+R"
            "finish" -> {
                require(result != null && result.matches(Regex("(?:[BW]\\+(?:R|[0-9]+(?:\\.[0-9]+)?)|0|Void)"))) { localized.getString(R.string.enter_a_valid_agreed_result) }
                current.result = result
            }
            else -> error(localized.getString(R.string.unsupported_command))
        }
        positionChanged(completedMove = op == "pass")
        completed?.invoke(!storageError)
    }
    fun setThreshold(value: Double) {
        require(value.isFinite() && value in 0.0..100.0)
        check(!review && !storageError) { localized.getString(R.string.change_teaching_settings_in_an_active_game) }
        val current = game ?: error(localized.getString(R.string.start_a_teaching_game))
        current.threshold = value; saveGame(); changed?.invoke()
    }
    private fun acceptGamePosition(opponentMove: Int? = null) {
        val current = game ?: return
        val full = IntArray(361)
        current.board.forEachIndexed { p, c -> full[BoardPosition.fullPoint(p, current.size)] = c }
        position.accept(full, current.id + ":" + revision, opponentMove?.let { BoardPosition.fullPoint(it, current.size) })
    }
    private fun stage(event: String, detail: String = "") {
        android.util.Log.i("SmartGoTiming", "${SystemClock.elapsedRealtime()} $event $detail".trimEnd())
    }

    private fun physical(board: IntArray?) {
        val now = SystemClock.elapsedRealtime()
        studyReview?.let { review ->
            if (foreground) review.sensors(board, now) { point -> studyMove?.invoke(point) }
            else review.resetSensors()
            updateLights()
            changed?.invoke()
            return
        }
        if (board == null || position.observed?.contentEquals(board) != true) {
            clearSuggestions()
            if (runningGame || desktopConnected) stage(if (board == null) "sensor unavailable" else "sensor placement change")
        }
        if (finishedGame) { clearSuggestions(); updateLights(); changed?.invoke(); return }
        if (remoteGame) {
            val current = game ?: return
            acceptGamePosition()
            position.observe(board, now)
            val cropped = board?.let { source -> IntArray(current.size * current.size) { source[BoardPosition.fullPoint(it, current.size)] } }
            val inside = (0 until current.size * current.size).map { BoardPosition.fullPoint(it, current.size) }.toSet()
            val outside = board?.indices?.any { it !in inside && board[it] != 0 } == true
            sync.update(current, if (outside) null else cropped, now, false)
            updateLights(); autoSubmit(); advanceCloud()
        } else {
            position.observe(board, now)
            updateLights()
        }
        changed?.invoke()
    }
    private fun autoSubmit() {
        if (studyReview != null || !foreground || starting || endingGame || releasing || !automaticMoves || storageError || !hardware.active || newGamePending || resumePending) return
        if (profile == "desktop" && (!desktopConnected || desktopBusy)) return
        if (remoteGame && !remote.connected) return
        try { confirmPhysicalMove() } catch (_: IllegalStateException) { /* Not a stable human proposal yet. */ }
        catch (_: IllegalArgumentException) {
            position.submitted(); notice = localized.getString(R.string.illegal_move_restore_the_accepted_position); changed?.invoke()
        }
    }
    private var desktopMoveInFlight: Int? = null
    val checkingPhysicalMove get() = desktopMoveInFlight != null

    fun confirmPhysicalMove() {
        check(studyReview == null && !resumePending && !storageError && hardware.active) { localized.getString(R.string.wait_for_a_connected_board_and_active) }
        val now = SystemClock.elapsedRealtime()
        if (profile == "desktop") {
            check(desktopConnected && !newGamePending) { localized.getString(R.string.reconnect_and_reconcile_first) }
            val state = desktop ?: error(localized.getString(R.string.connect_katrain_first))
            check(!state.optBoolean("review") && !state.optBoolean("two_passes") && state.optString("result").let { it.isEmpty() || it == "null" }) { localized.getString(R.string.no_active_game) }
            check(state.getJSONObject("record").getJSONObject("players").getJSONObject(state.getString("next_player")).getString("player_type") == "player:human") { localized.getString(R.string.wait_for_your_turn) }
            val size = state.getJSONArray("board_size").getInt(0)
            val color = state.getString("next_player")
            val stone = if (color == "B") 1 else 2
            check(!state.optBoolean("teaching_evaluating")) { localized.getString(R.string.wait_for_move_evaluation) }
            val flagged = movePoint(state.optString("teaching_original"), size)
            val prisoners = pendingMove(size)?.prisoners.orEmpty()
            val point = position.proposal(stone, size, now, correction = flagged != null, allowRemoved = true, prisoners = prisoners)
                ?.takeUnless { it == flagged } ?: error(localized.getString(R.string.wait_for_one_stable_valid_placement))
            check(position.matchesMove(stone, size, point, prisoners)) { localized.getString(R.string.restore_unrelated_stones) }
            check(!checkingPhysicalMove && !desktopBusy && state.optBoolean("observation_stable")) { localized.getString(R.string.wait_for_desktop_sensor_synchronization) }
            val remotePhysical = IntArray(361)
            val reported = state.getJSONArray("physical")
            for (i in 0 until reported.length()) {
                val stone = reported.getJSONArray(i)
                val x = stone.getInt(0) + (19 - size) / 2
                val y = stone.getInt(1) + (19 - size) / 2
                check(x in 0..18 && y in 0..18)
                remotePhysical[y * 19 + x] = if (stone.getString(2) == "B") 1 else 2
            }
            check(remotePhysical.contentEquals(position.observed)) { localized.getString(R.string.wait_for_the_desktop_to_receive_this) }
            position.submitted(point, size)
            desktopMoveInFlight = point
            stage("desktop verification requested")
            desktopCommand("physical_proposal", JSONObject().put("point", JSONArray(listOf(point % size, point / size)))
                .put("color", color).put("physical", JSONArray(position.observed!!.toList()))) {
                desktopMoveInFlight = null
                changed?.invoke()
            }
        } else {
            val current = game ?: error(localized.getString(R.string.start_a_game))
            check(remote.connected && runningGame && !review && current.result == null && !current.twoPasses && current.next == current.human) { localized.getString(R.string.wait_for_your_turn) }
            val predicted = pendingMove(current.size)
            val point = position.proposal(current.human, current.size, now, allowRemoved = true, prisoners = predicted?.prisoners.orEmpty())
                ?: error(localized.getString(R.string.wait_for_one_stable_valid_placement))
            val observed = position.observed!!
            val move = requireNotNull(predicted) { localized.getString(R.string.illegal_move) }
            check(position.matchesMove(current.human, current.size, point, move.prisoners)) { localized.getString(R.string.restore_unrelated_stones) }
            priorAnalysis = analysis; current.play(point); position.submitted(); positionChanged(completedMove = true)
            physical(observed)
        }
    }
    private fun analysisQuery(forPlay: Boolean): JSONObject {
        val current = game ?: error(localized.getString(R.string.start_a_game))
        return current.query(if (forPlay) playingVisits else visits)
            .put("initialPlayer", "B")
            .put("overrideSettings", JSONObject().put("reportAnalysisWinratesAs", "BLACK"))
    }

    private fun requestGameAnalysis(forPlay: Boolean) {
        check(remote.connected) { localized.getString(R.string.connect_first, providerName) }
        val query = analysisQuery(forPlay)
        val key = "$profile:$query"
        cache[key]?.let {
            if (forPlay) playAnalysis = it else analysis = it
            game?.rememberEvaluation(it, analysisSettings(query))
            return
        }
        if (queryId != null) return
        queryRevision = revision
        requestKey = key
        queryId = remote.analyze(query)
    }

    private fun advanceCloud() {
        val current = game ?: return
        if (studyReview != null || !runningGame || review || storageError || current.result != null || !remote.connected) return
        val forPlay = current.next != current.human && !current.twoPasses
        val synchronized = sync.fresh(SystemClock.elapsedRealtime())
        if (analysis == null && !generalFailed &&
            (visualization != null || showWinrate || analysisRequested || afterEach && completedPosition && synchronized || current.teaching)) {
            try { requestGameAnalysis(false) } catch (_: Exception) { generalFailed = true }
        }
        if (!forPlay || !synchronized || failedRevision == revision || queryId != null) return
        try {
            requestGameAnalysis(true)
            val played = playAnalysis ?: return
            val candidates = played.optJSONArray("moveInfos") ?: JSONArray()
            for (i in 0 until candidates.length()) {
                try {
                    val move = current.point(candidates.getJSONObject(i).getString("move"))
                    priorAnalysis = analysis; current.play(move); positionChanged(completedMove = true, opponentMove = move); return
                } catch (_: IllegalArgumentException) {}
            }
            failedRevision = revision
            notice = localized.getString(R.string.no_legal_engine_candidate_retry_analysis)
        } catch (_: Exception) { failedRevision = revision; notice = localized.getString(R.string.engine_move_unavailable_retry_analysis) }
    }

    private fun analysisFinished(id: String, value: JSONObject?) {
        if (id != queryId) return
        queryId = null
        if (queryRevision == -1) {
            notice = if (value != null) localized.getString(R.string.test_analysis_succeeded) else localized.getString(R.string.test_analysis_failed_see_connection_status)
            changed?.invoke(); return
        }
        val key = requestKey ?: return
        if (value != null) cache[key] = value
        if (queryRevision != revision) return
        val matchesGeneral = key == "$profile:${analysisQuery(false)}"
        val matchesPlay = key == "$profile:${analysisQuery(true)}"
        if (value == null) {
            if (matchesGeneral) generalFailed = true
            if (matchesPlay) failedRevision = revision
            notice = localized.getString(R.string.analysis_unavailable_check_the_provider_status_and)
        } else {
            if (matchesGeneral || matchesPlay)
                game?.rememberEvaluation(value, analysisSettings(analysisQuery(matchesPlay)))
            if (matchesGeneral) analysis = value
            if (matchesPlay) playAnalysis = value
            val current = game ?: return
            // Older standalone teaching saves keep their existing game behavior.
            if (matchesGeneral && current.teaching && !review && current.moves.lastOrNull()?.color == current.human) {
                val before = priorAnalysis?.optJSONObject("rootInfo")?.optDouble("scoreLead") ?: Double.NaN
                val after = value.optJSONObject("rootInfo")?.optDouble("scoreLead") ?: Double.NaN
                val loss = scoreLoss(before, after, current.human)
                if (loss != null && loss > current.threshold) {
                    current.feedback = localized.getString(R.string.last_move_lost_f_points_restore_the).format(loss)
                    current.undo(); positionChanged()
                }
            }
        }
        publishSuggestions(); updateLights(); advanceCloud(); changed?.invoke()
    }
    fun capturePoints(size: Int): Set<Int> = if (remoteGame) game?.lastCaptured().orEmpty()
        else pointsFromDesktop("last_captures", size)

    fun pendingMove(size: Int): PhysicalMove? {
        val color = if (nextColor == "B") 1 else 2
        if (remoteGame) {
            val current = game ?: return null
            if (review || current.next != current.human || current.twoPasses || current.result != null) return null
            val point = position.provisionalPoint(color, size) ?: return null
            return position.preview(point, color, size) { current.after(point) }
        }
        val state = desktop ?: return null
        if (!desktopConnected || state.optBoolean("review") || twoPasses || finishedGame) return null
        val players = state.optJSONObject("record")?.optJSONObject("players")
        if (players?.optJSONObject(nextColor)?.optString("player_type") != "player:human") return null
        if (state.optBoolean("teaching_evaluating")) {
            val point = movePoint(state.optString("teaching_attempt"), size) ?: return null
            return PhysicalMove(point, pointsFromDesktop("teaching_captures", size)).takeIf {
                position.observed?.get(BoardPosition.fullPoint(point, size)) == color
            }
        }
        val flagged = movePoint(state.optString("teaching_original"), size)
        val point = desktopMoveInFlight ?: position.provisionalPoint(color, size, correction = flagged != null)
            ?.takeUnless { it == flagged } ?: return null
        return position.preview(point, color, size) {
            val before = IntArray(size * size) { position.accepted[BoardPosition.fullPoint(it, size)] }
            boardAfterMove(size, before, point, color)
        }
    }

    private fun pointsFromDesktop(key: String, size: Int): Set<Int> {
        if (remoteGame) return emptySet()
        val list = desktop?.optJSONArray(key) ?: return emptySet()
        return (0 until list.length()).mapNotNull { i ->
            val p = list.optJSONArray(i) ?: return@mapNotNull null
            val x = p.optInt(0, -1); val y = p.optInt(1, -1)
            if (x in 0 until size && y in 0 until size) y * size + x else null
        }.toSet()
    }

    private fun updateLights() {
        if (!hardware.active) return
        if (foreground) studyReview?.let { it.lights(hardware); return }
        val size = if (remoteGame) game?.size else desktop?.optJSONArray("board_size")?.optInt(0)
        val connected = if (remoteGame) remote.connected else desktopConnected
        if (finishedGame) {
            hardware.clearGameLights()
            return
        }
        if (!foreground || starting || size == null || review || (profile == "desktop" && desktop?.optBoolean("review") == true)) {
            val reason = when {
                !foreground -> "background"
                starting -> "new game setup"
                review || desktop?.optBoolean("review") == true -> "saved game review"
                else -> "no accepted board state"
            }
            hardware.display(emptyMap(), 19, reason = reason)
            return
        }
        if (!connected) {
            hardware.display(emptyMap(), size, reason = "companion/provider disconnected")
            return
        }
        val pattern = suggestionPreview()
        if (visualization != null && !position.differs()) {
            val board = hardware.observed ?: return
            val local = IntArray(size * size) { board[BoardPosition.fullPoint(it, size)] }
            val marks = marks(size, local).orEmpty()
            // shortcut: cap the physical overlay at twelve lights until the board power budget is measured.
            val selected = if (visualization == BoardAnalysis.OWNERSHIP)
                marks.groupBy { it.rgb and 255 == 0 }.values.flatMap { group -> group.sortedByDescending { it.weight }.take(6) }
            else marks.sortedByDescending { it.weight }.take(12)
            selected.forEach { pattern[BoardPosition.fullPoint(it.point, size)] = it.rgb }
        }
        val turn = if (twoPasses) 0 else when (nextColor) { "B" -> 1; "W" -> 2; else -> 0 }
        hardware.display(position.corrections(size, pendingMove(size)?.prisoners.orEmpty()), size, pattern, turn = turn,
            reason = when {
                twoPasses -> "both players passed"
                desktop?.optBoolean("teaching_evaluating") == true && !remoteGame -> "teaching evaluation"
                position.differs() -> "physical reconciliation"
                else -> "accepted match position"
            })
    }
    override fun onTaskRemoved(rootIntent: Intent?) { requestExit() }
    override fun onDestroy() {
        stopping = true; desktopGeneration++; changed = null; cloud.disconnect(); kifubara.disconnect()
        studyIO.shutdown()
        handler.removeCallbacksAndMessages(null)
        io.execute { hardware.stop() }; io.shutdown()
        super.onDestroy()
    }
}

internal fun scoreLoss(beforeBlack: Double, afterBlack: Double, player: Int): Double? =
    if (beforeBlack.isFinite() && afterBlack.isFinite()) max(0.0, (beforeBlack - afterBlack) * if (player == 1) 1 else -1) else null
