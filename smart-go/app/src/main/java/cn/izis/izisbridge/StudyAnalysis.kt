package cn.izis.izisbridge

import android.os.Handler
import org.json.JSONObject
import kotlin.math.abs

internal enum class StudyEngine(val label: String, val credential: String) {
    LOCAL("Local KataGo", "desktop"), READ19("Read19", "cloud"), KIFUBARA("Kifubara", "kifubara");
    fun title(context: android.content.Context) = if (this == LOCAL) context.getString(R.string.local_katago) else label
}

internal fun analysisSettings(query: JSONObject) = JSONObject().apply {
    for (key in listOf("rules", "komi", "maxVisits", "humanRank", "reportAnalysisWinratesAs", "opponentMaxTime")) {
        if (query.has(key)) put(key, query.get(key))
    }
}

internal data class StudyEvaluation(val engine: String, val result: JSONObject) {
    fun text(context: android.content.Context): String = buildList {
        add(if (engine == StudyEngine.LOCAL.label) context.getString(R.string.local_katago) else engine)
        if (engine == "ELF OpenGo") add(context.getString(R.string.study_komi))
        result.optString("model").takeIf { it.isNotBlank() }?.let { add(context.getString(R.string.model_label, it)) }
        val root = result.optJSONObject("rootInfo")
        root?.optDouble("winrate")?.takeIf { it in 0.0..1.0 }?.let { add(context.getString(R.string.study_probability, it * 100, (1 - it) * 100)) }
        root?.optDouble("scoreLead")?.takeIf { it.isFinite() }?.let {
            add(context.getString(R.string.estimated_lead, context.scoreLeadText(it)))
        }
        root?.optInt("visits")?.takeIf { it > 0 }?.let { add(context.getString(R.string.visits, it)) }
    }.joinToString("\n")
}

internal data class StudyCandidate(val point: Int?, val coordinate: String, val rank: Int, val detail: String,
                                   val screenRgb: Int, val ledRgb: Int)

internal fun studyCandidates(game: StudyGame, position: StudyPosition, layer: BoardAnalysis,
                             evaluation: StudyEvaluation): List<StudyCandidate> {
    val result = evaluation.result
    if (layer == BoardAnalysis.POLICY) return policyCandidates(result, game.size, position.board).orEmpty()
        .mapIndexed { index, move ->
            StudyCandidate(move.point, game.coordinate(move.point), index + 1, "%.1f%%".format(move.probability * 100),
                0x254f77, if (index == 0) 0x000008 else 0x000005)
        }
    if (layer != BoardAnalysis.BEST) return emptyList()
    val side = if (position.next == 1) "B" else "W"
    return searchedMoves(result.optJSONArray("moveInfos"), game.size, side, position.board).distinctBy { it.point }
        .take(4).mapIndexed { index, move ->
            val percentage = move.winrate?.let { "%.1f%%".format((if (position.next == 1) it else 1 - it) * 100) }.orEmpty()
            val elf = (0 until (result.optJSONArray("moveInfos")?.length() ?: 0))
                .firstNotNullOfOrNull { result.getJSONArray("moveInfos").optJSONObject(it)?.takeIf { it.optString("move") == move.gtp } }
            val detail = listOf(percentage,
                "ELF recommendation".takeIf { elf?.optBoolean("recommended") == true }.orEmpty(),
                "Played".takeIf { elf?.optBoolean("played") == true }.orEmpty()).filter(String::isNotEmpty).joinToString(" · ")
            StudyCandidate(move.point, game.coordinate(move.point), index + 1, detail,
                if (index == 0) 0x176342 else 0x254f77, if (index == 0) 0x000800 else 0x000008)
        }
}

internal fun studyLayers(value: StudyEvaluation): List<BoardAnalysis> = buildList {
    if ((value.result.optJSONArray("moveInfos")?.length() ?: 0) > 0) add(BoardAnalysis.BEST)
    if (value.result.has("policy")) add(BoardAnalysis.POLICY)
    if (value.result.has("ownership")) add(BoardAnalysis.OWNERSHIP)
}

private val elfComment = Regex("""\s*(0(?:\.\d+)?|1(?:\.0+)?)\s+(\d+)\s*""")
internal fun elfStats(node: StudyNode): Pair<Double, Int>? = elfComment.matchEntire(node["C"])?.let {
    (it.groupValues[1].toDouble()) to (it.groupValues[2].toIntOrNull() ?: return null)
}

internal fun hasRecordedAnalysis(game: StudyGame, node: StudyNode): Boolean =
    node.values(EVALUATION).any { savedEvaluation(it) != null } || listOf("LZ", "KT").any { node[it].isNotBlank() } ||
        game.elf && (elfStats(node) != null || node.children.any { elfStats(it) != null })

private fun savedEvaluation(value: String): JSONObject? {
    val result = runCatching { JSONObject(value) }.getOrNull() ?: return null
    val root = result.optJSONObject("rootInfo")
    // The 0.6 Library synthesized this shape from a depth-only chart.
    if (result.length() == 2 && result.optString("engine") in listOf("KataGo", "Kifubara KataGo") &&
        root?.length() == 1 && root.has("winrate")) return null
    return result
}

internal fun recordedAnalysis(game: StudyGame, node: StudyNode): List<StudyEvaluation> = buildList {
    for (json in node.values(EVALUATION)) savedEvaluation(json)?.let {
        add(StudyEvaluation(it.optString("engine", "Recorded KataGo"), it))
    }
    if (game.elf) {
        val stats = elfStats(node)
        val candidates = org.json.JSONArray()
        val played = node.children.firstOrNull()
        node.children.sortedByDescending { it["TE"].isNotEmpty() }.forEachIndexed { order, child ->
            val next = game.move(child)
            val evaluated = elfStats(child)
            if (next != null && evaluated != null) {
                candidates.put(JSONObject().put("move", game.coordinate(next.point)).put("order", order)
                    .put("winrate", evaluated.first).put("visits", evaluated.second)
                    .put("recommended", child["TE"].isNotEmpty()).put("played", child === played))
            }
        }
        if (stats != null || candidates.length() > 0) add(StudyEvaluation("ELF OpenGo", JSONObject()
            .put("rootInfo", stats?.let { JSONObject().put("winrate", it.first).put("visits", it.second) })
            .put("moveInfos", candidates)))
    }
    if (node["LZ"].isNotBlank()) {
        val text = node["LZ"]
        val fields = text.lineSequence().first().split(Regex("\\s+"))
        add(StudyEvaluation("Leela Zero ${fields.firstOrNull().orEmpty()}".trim(), JSONObject().put("recordedText", text)))
    }
    if (node["KT"].isNotBlank()) {
        val parsed = runCatching { readKaTrain(game, node) }.getOrElse {
            JSONObject().put("recordedText", "Embedded KaTrain analysis uses an unsupported format.")
        }
        add(StudyEvaluation("KaTrain · KataGo", parsed))
    }
}

@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
private fun readKaTrain(game: StudyGame, node: StudyNode): JSONObject {
    require(game.root["KTV"] in listOf("", "1.0"))
    val encoded = node.values("KT")
    require(encoded.size >= 3)
    fun unpack(index: Int) = java.util.zip.GZIPInputStream(
        kotlin.io.encoding.Base64.Default.decode(encoded[index]).inputStream()
    ).use { it.readStudyDocument(1_000_000) }
    fun float16(index: Int, count: Int): org.json.JSONArray? {
        val bytes = unpack(index)
        if (bytes.isEmpty()) return null
        require(bytes.size == 2 * count)
        val data = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        return org.json.JSONArray(List(count) {
            val value = data.short.toInt() and 0xffff
            val sign = if (value and 0x8000 != 0) -1 else 1
            val exponent = (value shr 10) and 31
            val fraction = value and 1023
            require(exponent < 31)
            if (exponent == 0) sign * Math.scalb(fraction.toDouble(), -24)
            else sign * Math.scalb((1024 + fraction).toDouble(), exponent - 25)
        })
    }
    val main = JSONObject(unpack(2).toString(Charsets.UTF_8))
    val moves = main.optJSONObject("moves")
    val candidates = moves?.keys()?.asSequence()?.map { moves.getJSONObject(it) }?.sortedBy { it.optInt("order", Int.MAX_VALUE) }?.toList()
    return JSONObject().put("rootInfo", main.optJSONObject("root")).put("moveInfos", candidates?.let { org.json.JSONArray(it) })
        .put("ownership", float16(0, game.size * game.size)).put("policy", float16(1, game.size * game.size + 1))
}

internal class StudyAnalysis(private val handler: Handler, private val service: TrainingService, private val activity: MainActivity) {
    private var generation = 0
    private var remote: Read19Connection? = null
    private var provider: StudyEngine? = null
    private var cloudQuery: String? = null
    private var timer: Runnable? = null
    private var desktopCancellation: (() -> Unit)? = null
    var busy = false
        private set

    fun close() {
        generation++
        busy = false
        timer?.let(handler::removeCallbacks)
        timer = null
        remote?.disconnect(cloudQuery)
        remote = null
        cloudQuery = null
        provider = null
        pendingCloud = null
        desktopCancellation?.invoke()
        desktopCancellation = null
    }

    fun analyze(engine: StudyEngine, request: JSONObject, completed: (Result<StudyEvaluation>) -> Unit) {
        check(!busy) { activity.getString(R.string.analysis_busy) }
        val version = ++generation
        busy = true
        fun finish(result: Result<JSONObject>) {
            if (version != generation || !busy) return
            timer?.let(handler::removeCallbacks)
            timer = null
            busy = false
            desktopCancellation = null
            completed(result.map {
                it.remove("id")
                it.put("engine", engine.label)
                it.put("settings", analysisSettings(request))
                StudyEvaluation(engine.label, it)
            })
        }
        if (engine == StudyEngine.LOCAL) {
            var retried = false
            fun send() {
                if (version != generation) return
                desktopCancellation = service.reviewQuery(request) { result ->
                    if (version != generation) return@reviewQuery
                    if (!retried && result.exceptionOrNull() is java.io.IOException) {
                        retried = true
                        activity.withComputer(service, cancelled = { finish(result) }) { send() }
                    } else finish(result)
                }
            }
            send()
            return
        }
        val credential = runCatching { service.credentials.get(engine.credential) }.getOrNull()
        if (credential.isNullOrBlank()) {
            finish(Result.failure(IllegalStateException(activity.getString(R.string.configure_engine, engine.title(activity)))))
            return
        }
        if (provider != engine) {
            remote?.disconnect()
            remote = null
            provider = engine
        }
        val existing = remote
        val client = existing ?: Read19Connection(activity::getString, {}, { id, result ->
            handler.post {
                if (id != cloudQuery) return@post
                pendingCloud?.also { pendingCloud = null }?.invoke(result)
            }
        }, engine == StudyEngine.KIFUBARA).also { it.configure(credential); remote = it }
        var sent = false
        fun fail(reason: String) {
            pendingCloud = null
            cloudQuery = null
            remote?.disconnect()
            remote = null
            finish(Result.failure(IllegalStateException(reason)))
        }
        pendingCloud = { result ->
            cloudQuery = null
            if (result == null) fail(client.status.message.ifBlank { activity.getString(R.string.analysis_rejected, engine.title(activity)) })
            else finish(Result.success(result))
        }
        val timeout = android.os.SystemClock.elapsedRealtime() + 95_000
        client.connect()
        val poll = object : Runnable {
            override fun run() {
                if (version != generation || !busy || pendingCloud == null) return
                if (!sent && client.connected) {
                    runCatching { client.analyze(request) }.onSuccess { cloudQuery = it; sent = true }.onFailure { fail(it.message ?: activity.getString(R.string.analysis_send)) }
                } else if (android.os.SystemClock.elapsedRealtime() >= timeout ||
                    !client.connected && client.status.state != ConnectionState.CONNECTING) {
                    fail(client.status.message.ifBlank { activity.getString(R.string.engine_timeout, engine.title(activity)) })
                }
                if (timer === this && pendingCloud != null) handler.postDelayed(this, 200)
            }
        }
        timer = poll
        handler.post(poll)
    }
    private var pendingCloud: ((JSONObject?) -> Unit)? = null
}
