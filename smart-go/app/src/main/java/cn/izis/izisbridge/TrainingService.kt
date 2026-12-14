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

internal enum class OpponentSpeed(val label: String, val visits: Int, val seconds: Double) {
    VERY_FAST("Very fast", 16, 0.35), FAST("Fast", 32, 0.75), BALANCED("Balanced", 64, 2.0), DEEP("Deep", 400, 8.0)
}

class TrainingService : Service() {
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
            handler.post { completed(Result.failure(IllegalStateException("Configure Local Computer pairing first"))) }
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
                checkNotNull(response) { "Local analysis timed out" }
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
                checkNotNull(client) { "Configure Local Computer pairing first" }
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
    val providerName: String get() = when (profile) { "cloud" -> "Read19"; "kifubara" -> "Kifubara"; else -> "Local computer" }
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
    val teachingMessage get() = if (profile == "desktop") desktop?.optString("teaching_message").orEmpty() else ""
    val canKeepTeachingMove get() = profile == "desktop" && desktop?.optBoolean("teaching_keep_ready") == true
    val displayAnalysis: JSONObject? get() = if (remoteGame) analysis else
        desktop?.optJSONObject("position_analysis")?.takeIf { desktop?.optInt("analysis_visits") == visits }
    internal val winrateHistory get() = if (remoteGame) game?.winrates.orEmpty() else
        readWinrateHistory(desktop?.optJSONObject("winrate_history"))
    val analysisProblem: String? get() = when {
        remoteGame && !remote.connected -> "Connect $providerName to analyze."
        !remoteGame && !desktopConnected -> "Connect Local Computer to analyze."
        generalFailed -> "Analysis unavailable. Tap Retry analysis."
        !remoteGame -> desktop?.optString("analysis_issue")?.takeIf { it.isNotBlank() }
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
        check(!resumePending && !starting && !newGamePending) { "Wait for the current game request" }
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
                            notice = "Connect the computer to open this game."; changed?.invoke(); done(false); return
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
                notice = e.message ?: "Unable to open this game"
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
            try { connect() } catch (e: IllegalStateException) { wantProvider = false; notice = e.message ?: "Provider unavailable" }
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
        cloud = Read19Connection({ handler.post { persistUsage(); changed?.invoke() } }, { id, result -> handler.post { analysisFinished(id, result) } })
        kifubara = Read19Connection({ handler.post { changed?.invoke() } }, { id, result -> handler.post { analysisFinished(id, result) } }, true)
        hardware = BoardHardware(this, { value -> handler.post { hardwareStatus = value; changed?.invoke() } },
            { board -> handler.post { physical(board) } }, analyze = { mode -> handler.post { selectVisualization(mode) } })
        try {
            clientId = credentials.get("client") ?: UUID.randomUUID().toString().also { credentials.put("client", it) }
            credentials.get("cloud")?.let { cloud.configure(it) }
            credentials.get("kifubara")?.let { kifubara.configure(it) }
            credentials.get("desktop")?.let { configureDesktop(JSONObject(it), false) }
        } catch (_: Exception) { notice = "Secure storage unavailable. Replace credentials; no secrets were recovered." }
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
                cloud.status.quota = usageText(cloud.lastUsage!!) + "\nLast successful value retained"
            } catch (_: Exception) {}
        }
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("board", "IZIS Open Go board connection", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, TrainingService::class.java).setAction("stop"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, NotificationCompat.Builder(this, "board").setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.app_name)).setContentText("Tap to return; Stop releases board access")
            .setContentIntent(open).setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stop).build())
        handler.post(heartbeat)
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
        check(!desktopConnected && !cloud.connected && !kifubara.connected && !desktopBusy) { "Disconnect before changing profile" }
        cloud.disconnect(); kifubara.disconnect()
        if (profile != value) { game = null; analysis = null; playAnalysis = null; clearSuggestions() }
        profile = value
        getSharedPreferences("ui", MODE_PRIVATE).edit().putString("profile", value).apply()
        runningGame = false; changed?.invoke()
    }
    fun configureCloud(value: String) {
        check(!cloud.connected) { "Disconnect before replacing credentials" }
        val valid = validateCloudCredential(value)
        credentials.put("cloud", valid); cloud.configure(valid); cache.clear()
        getSharedPreferences("ui", MODE_PRIVATE).edit().remove("usage").remove("usageTime").remove("cloudCheck").apply()
        changed?.invoke()
    }
    fun configureKifubara(value: String) {
        check(!kifubara.connected) { "Disconnect before replacing credentials" }
        val valid = validateKifubaraUrl(value)
        credentials.put("kifubara", valid); kifubara.configure(valid); cache.clear()
    }
    internal fun configureFromPhone(provider: String, fields: Map<String, String>) {
        if (provider == "cloud" || provider == "kifubara") {
            fields["computer"]?.let { fingerprint ->
                val desktop = JSONObject(requireNotNull(credentials.get("desktop")))
                require(fingerprint.matches(Regex("[a-f0-9]{64}")) && fingerprint == desktop.getString("fingerprint"))
            }
            require(credentials.get(provider) == null || fields["replace"] == "yes")
        }
        when (provider) {
            "desktop" -> configureDesktop(phoneDesktopPairing(fields, credentials.get("desktop")?.let { JSONObject(it) }))
            "cloud" -> configureCloud(fields.getValue("credential"))
            "kifubara" -> configureKifubara(fields.getValue("credential"))
            else -> error("Unknown provider")
        }
    }

    fun checkProvider(value: String) {
        check(profile == value || !desktopConnected && !remote.connected && !starting) { "Disconnect the current provider first" }
        if (profile != value) selectProfile(value)
        checkConnection()
    }
    fun forgetDesktop() {
        check(!desktopConnected && !desktopBusy && !gameInProgress) { "Close the game and disconnect first" }
        credentials.remove("desktop")
        desktopClient = null
        desktopStatus.apply { state = ConnectionState.NOT_CONFIGURED; configuration = "Not configured"; message = ""; lastCheck = 0 }
        changed?.invoke()
    }

    fun configureDesktop(value: JSONObject, save: Boolean = true) {
        check(!desktopConnected && !desktopBusy) { "Disconnect before replacing pairing" }
        val connection = DesktopConnection(value.getString("host"), value.getInt("port"), value.getString("fingerprint"), value.getString("token"))
        if (save) credentials.put("desktop", value.toString())
        desktopClient = connection
        desktopStatus.apply { state = ConnectionState.UNTESTED; configuration = "Configured"; message = ""; lastCheck = 0 }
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
            check(queryId == null) { "Wait for the current analysis" }
            queryRevision = -1
            queryId = remote.analyze(GoGame(9).query(2))
        }
    }
    fun refreshUsage() { cloud.refreshUsage(true) }
    fun startBoard() {
        check(!hardware.active) { "Board already active" }

        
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
                desktopStatus.network = "Disconnected"; desktopBusy = false
                changed?.invoke(); done()
            }
        }
    }
    fun closeGame(done: () -> Unit) {
        check(!storageError && !newGamePending && !starting && !endingGame && !resumePending &&
            !desktopBusy && !checkingPhysicalMove) { "Wait for the move or save to finish before closing" }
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
        check(!isOpen(record)) { "Close this game before deleting it" }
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
            notice = "Connect IZIS Open Companion first"; changed?.invoke(); completed?.invoke(false); return
        }
        val connection = desktopClient ?: run { notice = "Configure desktop pairing first"; changed?.invoke(); completed?.invoke(false); return }
        if (desktopBusy) { notice = "Desktop request in progress"; changed?.invoke(); completed?.invoke(false); return }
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
                    if (version != desktopGeneration) { notice = "Request interrupted; reconnect to reconcile its outcome"; completed?.invoke(false); return@post }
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
                            check(result.has("controller_epoch")) { "Use IZIS Open Companion" }
                            if (desktop?.optInt("revision") != result.optInt("revision") ||
                                desktop?.optBoolean("review") != result.optBoolean("review")) analysisPositionChanged()
                            if (op == "acquire") {
                                position.reset(); stream = UUID.randomUUID().toString(); sensorSequence = 0
                            }
                            if (desktopConnected && result.optString("controller") != "touchscreen") {
                                desktopConnected = false; position.reset()
                                notice = "Computer control lost. Reconnecting to reconcile the game."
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
                                network = "Computer reachable"; authentication = "Paired and authenticated"
                                analysis = "KaTrain: ${result.optBoolean("katrain")} · KataGo available: ${result.optBoolean("engine")} · ${result.optString("analysis")} · Test: ${result.optString("test_analysis")}"
                                message = result.optString("status"); lastCheck = System.currentTimeMillis()
                            }
                            if (op == "acquire") { desktopConnected = true; getSharedPreferences("ui", MODE_PRIVATE).edit().putString("successfulProfile", "desktop").apply() }
                        }
                        notice = result.optJSONObject("proposal")?.let {
                            if (it.optBoolean("accepted")) "" else it.optString("reason", "Move rejected; restore the accepted position")
                        } ?: ""
                        storageError = false
                    } catch (_: UnsupportedOperationException) {
                        desktopStatus.state = ConnectionState.UNSUPPORTED
                        notice = "Unsupported desktop protocol; update the desktop integration"
                        desktopStatus.message = notice
                        storageError = true
                    } catch (_: Exception) {
                        notice = "Unable to validate or save desktop state; controls paused"
                        storageError = true
                    }
                    desktopBusy = false; persistUsage(); changed?.invoke(); completed?.invoke(!storageError)
                    if (op == "observe" && foreground) autoSubmit()
                }
            } catch (e: Exception) {
                handler.post {
                    if (version != desktopGeneration) { notice = "Request interrupted; reconnect to reconcile its outcome"; completed?.invoke(false); return@post }
                    desktopBusy = false
                    if (op in listOf("new", "analyze", "delete_game", "library", "finish", "opponent_speed") && e is DesktopCommandRejected) {
                        if (op == "analyze") generalFailed = true
                        notice = e.message.orEmpty()
                        changed?.invoke(); completed?.invoke(false); return@post
                    }
                    position.reset(); clearSuggestions(); reconnectAt = SystemClock.elapsedRealtime() + 2500
                    desktopConnected = false // Reacquire authoritative state before any further mutation.
                    val message = e.message.orEmpty()
                    desktopStatus.state = when {
                        message.startsWith("Authentication") -> ConnectionState.AUTH_ERROR
                        e is javax.net.ssl.SSLException -> ConnectionState.AUTH_ERROR
                        e is java.io.IOException -> ConnectionState.DISCONNECTED
                        else -> ConnectionState.BUSY
                    }
                    notice = when (e) {
                        is javax.net.ssl.SSLException -> "Computer identity changed. Check your computer before pairing again."
                        is java.io.IOException -> if (op in listOf("new", "physical_proposal", "resign", "finish")) "Request outcome unknown; reconnect to reconcile before continuing." else "Computer unreachable; saved game retained. Check the network."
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
        check(!starting && !newGamePending && !endingGame && !resumePending) { "Wait for the current game request to finish" }
        check(!storageError) { "Restore storage first" }
        if (profile == "desktop" && desktopClient == null || remoteGame && remote.status.configuration != "Configured" && !remote.connected) {
            notice = if (profile == "desktop") "Set up Local Computer pairing in Connections." else "Set up $providerName credentials in Connections."
            completed(false); return
        }
        wantProvider = true; starting = true
        val deadline = SystemClock.elapsedRealtime() + 30000
        val generation = desktopGeneration
        var attemptedBoard = false
        fun fail(message: String) { starting = false; notice = message; changed?.invoke(); completed(false) }
        try { if (profile == "desktop" && !desktopConnected || remoteGame && !remote.connected) connect() }
        catch (e: Exception) { fail(e.message ?: "Connection failed"); return }
        handler.post(object : Runnable {
            override fun run() {
                if (!starting || generation != desktopGeneration || SystemClock.elapsedRealtime() > deadline) {
                    fail(if (profile == "desktop" && !desktopConnected)
                        "Local Computer unreachable. Start the companion and try again."
                    else "Start timed out. Check the connection and clear the physical board."); return
                }
                val connected = if (profile == "desktop") desktopConnected else remote.connected
                if (profile == "desktop" && !connected && !desktopBusy && desktopStatus.state != ConnectionState.CONNECTING) {
                    fail(if (desktopStatus.state == ConnectionState.DISCONNECTED)
                        "Local Computer unreachable. Start the companion and try again."
                    else notice.ifBlank { "Check Local Computer pairing in Connections." })
                    return
                }
                if (!connected || desktopBusy) { handler.postDelayed(this, 100); return }
                try {
                    if (!hardware.active) {
                        if (!hardware.released) { handler.postDelayed(this, 100); return }
                        if (attemptedBoard) { fail("Board unavailable: $hardwareStatus"); return }
                        attemptedBoard = true
                        startBoard()
                    }
                    val observed = hardware.observed
                    if (observed == null) {
                        notice = "Waiting for fresh board sensors"; changed?.invoke(); handler.postDelayed(this, 100); return
                    }
                    if (observed.any { it != 0 }) { fail("Remove all stones from the board, then tap Start again."); return }
                    if (profile == "desktop" && (desktop?.optBoolean("observation_stable") != true ||
                        desktop?.optJSONArray("physical")?.length() != 0)) {
                        handler.postDelayed(this, 100); return
                    }
                    starting = false
                    newGame(size, color, teaching, difficulty, options = options, analysisDepth = analysisDepth) { ok ->
                        if (ok) { stream = UUID.randomUUID().toString(); sensorSequence = 0 }
                        completed(ok)
                    }
                } catch (e: Exception) { fail(e.message ?: "Startup failed") }
            }
        })
    }
    fun keepTeachingMove() {
        check(canKeepTeachingMove) { "Restore the flagged placement first" }
        check(position.stable(SystemClock.elapsedRealtime())) { "Wait for a stable placement" }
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
            notice = "Update the desktop companion and start a new game for this visualization"
        } else notice = ""
        publishSuggestions()
        updateLights()
        changed?.invoke()
    }

    fun toggleWinrate() {
        if (showWinrate) { showWinrate = false; changed?.invoke(); return }
        check(analysisScreen || review || desktop?.optBoolean("review") == true || !finishedGame && !position.differs()) {
            "Match the physical board before requesting analysis"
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
        check(!starting && !newGamePending) { "New game already pending" }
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
            check(desktopConnected) { "Connect the computer first" }
            check(options.length() == 0 || desktop?.optJSONObject("capabilities")?.optBoolean("smartgo_v04") == true) {
                "Update IZIS Open Companion for opponent options"
            }
            check(!options.has("rules") || desktop?.optJSONObject("capabilities")?.optBoolean("smartgo_v05") == true) {
                "Update IZIS Open Companion for custom rules"
            }
            val style = options.optString("strength")
            val capabilities = desktop?.optJSONObject("capabilities")
            if (style in opponentStyles && style.isNotBlank()) {
                check(style !in listOf("human", "pro") || capabilities?.optBoolean("human_model") == true) {
                    "Install the optional Human SL model using the desktop guide and restart the companion."
                }
                val styles = capabilities?.optJSONArray("styles")
                check(style == "human" || styles != null && (0 until styles.length()).any { styles.optString(it) == style }) {
                    "Update the desktop companion to use ${opponentStyles[style]}."
                }
            }
            check(options.optString("teaching") !in listOf("feedback", "review") ||
                desktop?.optJSONObject("capabilities")?.optBoolean("teaching_modes") == true) {
                "Update the desktop companion before using this teaching mode."
            }
            check(options.optInt("handicap") == 0 || desktop?.optJSONObject("capabilities")?.optBoolean("fixed_handicap") == true) {
                "Update the desktop companion before playing handicap games."
            }
            newGamePending = true
            val generation = desktopGeneration
            val until = SystemClock.elapsedRealtime() + 15000
            val send = object : Runnable {
                override fun run() {
                    if (generation != desktopGeneration || !desktopConnected || SystemClock.elapsedRealtime() > until) {
                        notice = "New game not sent; reconnect and try again"; finished(false); return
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
        check(!hardware.active || hardware.observed?.all { it == 0 } == true) { "Remove all stones from the board before starting a new game" }
        check(!storageError) { "Restore storage before starting a new game" }
        check(difficulty == "ai:default" && (!teaching || options.length() == 0) && options.optString("strength", "full") in listOf("full", "limited")) { "This provider supports full-strength KataGo games" }
        val human = when (color) { "B" -> 1; "W" -> 2; "random" -> if (java.security.SecureRandom().nextBoolean()) 1 else 2; else -> error("Invalid color") }
        position.reset()
        val rules = GameRules.read(options.optString("rules", "chinese"))
        val komi = options.optDouble("komi", rules.defaultKomi)
        require(komi in -100.0..100.0) { "Choose a valid komi" }
        setAnalysisOptions(analysisDepth, afterEach)
        game = GoGame(size, human, teaching, komi, rules).apply { provider = profile; playingVisits = if (options.optString("strength") == "limited") 16 else 64 }; review = false; reviewSource = null
        runningGame = true; positionChanged(completedMove = false)
        sync.reset()
        cloud.refreshUsage(); finished(!storageError)
    }
    fun openSaved(record: JSONObject, reviewing: Boolean) {
        if (record.getString("profile") == "desktop") {
            check(profile == "desktop") { "Select the desktop profile to resume or analyze this KaTrain game" }
            desktopCommand(if (reviewing) "review" else "resume", JSONObject().put("saved_id", record.getString("id")))
            return
        }
        check(profile == record.optString("provider", "cloud")) { "Select the saved game provider in Settings first" }
        check(game == null || finishedGame || !hardware.active || sync.fresh(SystemClock.elapsedRealtime())) { "Resolve physical correction first" }
        val restored = GoGame.restore(record)
        check(reviewing || restored.result == null) { "Finished game: use Review" }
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
        check(!hardware.active || sync.fresh(SystemClock.elapsedRealtime())) { "Correct the physical board before navigating" }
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
        catch (_: Exception) { storageError = true; runningGame = false; notice = "Autosave failed. Free storage; game remains in memory. Tap Retry save before continuing." }
    }
    fun retrySave() {
        check(remoteGame && !review && game != null) { "Open the active standalone game to retry saving" }
        saveGame(); if (!storageError) runningGame = true; changed?.invoke()
    }
    fun finishScore(dead: Set<Int>, neutral: Set<Int>, completed: (Boolean) -> Unit) {
        check(twoPasses && position.ready(SystemClock.elapsedRealtime())) { "Restore the physical board to the final position and leave the dead stones in place. Mark them on the screen, then confirm the score." }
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
        check(!finishedGame) { "Finished game — start a new game or review the saved record" }
        val ending = op == "resign" || op == "finish"
        check(!endingGame) { "Waiting for the game result to be saved" }
        if (profile == "desktop") {
            check(!storageError) { "Storage unavailable" }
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
                        notice = "The game result was not sent. Reconnect and try again."
                        finished(false); return
                    }
                    if (desktopBusy) { handler.postDelayed(this, 100); return }
                    desktopCommand(op, extra, ::finished)
                }
            })
            return
        }
        val current = game ?: error("Start or resume a game")
        check(!review && !storageError) { "Open an active game with working storage" }
        check(ending || sync.fresh(SystemClock.elapsedRealtime())) { "Resolve physical correction before changing the game" }
        when (op) {
            "pass" -> { check(current.next == current.human) { "Wait for the engine turn" }; priorAnalysis = analysis; current.play(null) }
            "undo" -> {
                if (toMove != null) require(toMove in 0 until current.moves.size) { "Choose an earlier move" }
                current.undo(if (toMove != null) current.moves.size - toMove
                    else if (current.moves.lastOrNull()?.color != current.human && current.moves.size > 1) 2 else 1)
            }
            "resign" -> current.result = "${if (current.human == 1) "W" else "B"}+R"
            "finish" -> {
                require(result != null && result.matches(Regex("(?:[BW]\\+(?:R|[0-9]+(?:\\.[0-9]+)?)|0|Void)"))) { "Enter a valid agreed result" }
                current.result = result
            }
            else -> error("Unsupported command")
        }
        positionChanged(completedMove = op == "pass")
        completed?.invoke(!storageError)
    }
    fun setThreshold(value: Double) {
        require(value.isFinite() && value in 0.0..100.0)
        check(!review && !storageError) { "Change teaching settings in an active game" }
        val current = game ?: error("Start a teaching game")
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
            position.submitted(); notice = "Illegal move; restore the accepted position"; changed?.invoke()
        }
    }
    private var desktopMoveInFlight: Int? = null
    val checkingPhysicalMove get() = desktopMoveInFlight != null

    fun confirmPhysicalMove() {
        check(studyReview == null && !resumePending && !storageError && hardware.active) { "Wait for a connected board and active game" }
        val now = SystemClock.elapsedRealtime()
        if (profile == "desktop") {
            check(desktopConnected && !newGamePending) { "Reconnect and reconcile first" }
            val state = desktop ?: error("Connect KaTrain first")
            check(!state.optBoolean("review") && !state.optBoolean("two_passes") && state.optString("result").let { it.isEmpty() || it == "null" }) { "No active game" }
            check(state.getJSONObject("record").getJSONObject("players").getJSONObject(state.getString("next_player")).getString("player_type") == "player:human") { "Wait for your turn" }
            val size = state.getJSONArray("board_size").getInt(0)
            val color = state.getString("next_player")
            val stone = if (color == "B") 1 else 2
            check(!state.optBoolean("teaching_evaluating")) { "Wait for move evaluation" }
            val flagged = movePoint(state.optString("teaching_original"), size)
            val prisoners = pendingMove(size)?.prisoners.orEmpty()
            val point = position.proposal(stone, size, now, correction = flagged != null, allowRemoved = true, prisoners = prisoners)
                ?.takeUnless { it == flagged } ?: error("Wait for one stable valid placement")
            check(position.matchesMove(stone, size, point, prisoners)) { "Restore unrelated stones" }
            check(!checkingPhysicalMove && !desktopBusy && state.optBoolean("observation_stable")) { "Wait for desktop sensor synchronization" }
            val remotePhysical = IntArray(361)
            val reported = state.getJSONArray("physical")
            for (i in 0 until reported.length()) {
                val stone = reported.getJSONArray(i)
                val x = stone.getInt(0) + (19 - size) / 2
                val y = stone.getInt(1) + (19 - size) / 2
                check(x in 0..18 && y in 0..18)
                remotePhysical[y * 19 + x] = if (stone.getString(2) == "B") 1 else 2
            }
            check(remotePhysical.contentEquals(position.observed)) { "Wait for the desktop to receive this placement" }
            position.submitted(point, size)
            desktopMoveInFlight = point
            stage("desktop verification requested")
            desktopCommand("physical_proposal", JSONObject().put("point", JSONArray(listOf(point % size, point / size)))
                .put("color", color).put("physical", JSONArray(position.observed!!.toList()))) {
                desktopMoveInFlight = null
                changed?.invoke()
            }
        } else {
            val current = game ?: error("Start a game")
            check(remote.connected && runningGame && !review && current.result == null && !current.twoPasses && current.next == current.human) { "Wait for your turn" }
            val predicted = pendingMove(current.size)
            val point = position.proposal(current.human, current.size, now, allowRemoved = true, prisoners = predicted?.prisoners.orEmpty())
                ?: error("Wait for one stable valid placement")
            val observed = position.observed!!
            val move = requireNotNull(predicted) { "Illegal move" }
            check(position.matchesMove(current.human, current.size, point, move.prisoners)) { "Restore unrelated stones" }
            priorAnalysis = analysis; current.play(point); position.submitted(); positionChanged(completedMove = true)
            physical(observed)
        }
    }
    private fun analysisQuery(forPlay: Boolean): JSONObject {
        val current = game ?: error("Start a game")
        return current.query(if (forPlay) playingVisits else visits)
            .put("initialPlayer", "B")
            .put("overrideSettings", JSONObject().put("reportAnalysisWinratesAs", "BLACK"))
    }

    private fun requestGameAnalysis(forPlay: Boolean) {
        check(remote.connected) { "Connect $providerName first" }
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
            notice = "No legal engine candidate; retry analysis"
        } catch (_: Exception) { failedRevision = revision; notice = "Engine move unavailable; retry analysis" }
    }

    private fun analysisFinished(id: String, value: JSONObject?) {
        if (id != queryId) return
        queryId = null
        if (queryRevision == -1) {
            notice = if (value != null) "Test analysis succeeded" else "Test analysis failed; see connection status"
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
            notice = "Analysis unavailable. Check the provider status and retry."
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
                    current.feedback = "Last move lost %.1f points. Restore the previous board and try again.".format(loss)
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
