package cn.izis.izisbridge

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class GoMove(val color: Int, val point: Int?)

/** Point 0 is the lower left. */
class GoGame(val size: Int, val human: Int = 1, val teaching: Boolean = false, val komi: Double = 7.5,
    val rules: GameRules = GameRules.CHINESE) {
    var id = UUID.randomUUID().toString().replace("-", "")
    val moves = mutableListOf<GoMove>()
    private val positions = mutableListOf(IntArray(size * size))
    private val evaluations = mutableMapOf<IntArray, JSONObject>()
    private val prisoners = mutableListOf(0)
    val board: IntArray get() = positions.last().copyOf()
    val next: Int get() = if (moves.isEmpty()) 1 else 3 - moves.last().color
    var result: String? = null
    var finalScore: GameScore? = null
        private set
    var threshold = 3.0
    var feedback = ""
    var provider = "cloud"
    var playingVisits = 64
    val twoPasses: Boolean get() = moves.size >= 2 && moves.takeLast(2).all { it.point == null }
    init { require(size in listOf(9, 13, 19) && human in 1..2 && komi.isFinite()) }

    fun neighbors(point: Int) = neighbors(size, point)
    fun group(position: IntArray, start: Int) = stoneGroup(size, position, start)
    fun lastCaptured(): Set<Int> {
        val before = positions.getOrNull(positions.lastIndex - 1) ?: return emptySet()
        return before.indices.filterTo(mutableSetOf()) { before[it] != 0 && positions.last()[it] == 0 }
    }

    fun captures(): IntArray = IntArray(3).also { totals ->
        moves.forEachIndexed { i, move -> totals[move.color] += prisoners[i + 1] }
    }
    fun after(point: Int?, color: Int = next): IntArray {
        require(color == next) { "Wrong turn" }
        if (point == null) return board
        val position = boardAfterMove(size, board, point, color)
        if (rules == GameRules.CHINESE) {
            require(positions.none { it.contentEquals(position) }) { "Superko: this position has already occurred" }
        } else {
            require(positions.getOrNull(positions.lastIndex - 1)?.contentEquals(position) != true) { "Ko" }
        }
        return position
    }
    fun play(point: Int?, color: Int = next) {
        check(result == null && !twoPasses) { "Game ended; undo or score" }
        val position = after(point, color)
        prisoners.add(positions.last().count { it == 3 - color } - position.count { it == 3 - color })
        moves.add(GoMove(color, point)); positions.add(position)
    }
    fun undo(count: Int = 1) {
        repeat(count.coerceAtMost(moves.size)) {
            moves.removeAt(moves.lastIndex)
            evaluations.remove(positions.removeAt(positions.lastIndex))
            prisoners.removeAt(prisoners.lastIndex)
        }
        winrates.keys.removeAll { it > moves.size }
        result = null
        finalScore = null
    }

    fun breakdown(dead: Set<Int> = emptySet(), neutral: Set<Int> = emptySet()) =
        scorePosition(size, board, rules, komi, captures(), dead, neutral)

    fun score(dead: Set<Int> = emptySet()) = breakdown(dead).lead.toDouble()

    fun finish(dead: Set<Int>, neutral: Set<Int>) {
        check(twoPasses && result == null) { "Both players must pass before scoring" }
        val score = breakdown(dead, neutral)
        finalScore = score
        result = score.result
    }

    fun gtp(point: Int?): String = if (point == null) "pass" else "${"ABCDEFGHJKLMNOPQRST"[point % size]}${point / size + 1}"
    fun point(gtp: String): Int? {
        if (gtp.equals("pass", true)) return null
        require(gtp.length in 2..3) { "Invalid engine move" }
        val x = "ABCDEFGHJKLMNOPQRST".indexOf(gtp[0].uppercaseChar())
        val y = (gtp.substring(1).toIntOrNull() ?: 0) - 1
        require(x in 0 until size && y in 0 until size) { "Invalid engine move" }
        return y * size + x
    }
    fun query(visits: Int = 40): JSONObject = JSONObject().put("boardXSize", size).put("boardYSize", size)
        .put("rules", rules.engine).put("komi", komi).put("maxVisits", visits).put("includePolicy", true)
        .put("includeOwnership", true).put("initialStones", JSONArray())
        .put("moves", JSONArray(moves.map { listOf(if (it.color == 1) "B" else "W", gtp(it.point)) }))

    fun sgf(): String {
        fun escape(s: String) = s.replace("\\", "\\\\").replace("]", "\\]").replace("\r", "")
        val out = StringBuilder("(;GM[1]FF[4]CA[UTF-8]AP[Izis:2]SZ[$size]KM[$komi]RU[${rules.sgf}]HA[0]")
        out.append("C[${rules.sgf} scoring.${if (moves.isEmpty()) " " + escape(feedback) else ""}]")
        val opponent = if (provider == "kifubara") "Kifubara KataGo" else "Read19 KataGo"
        out.append("PB[${if (human == 1) "Human" else opponent}]PW[${if (human == 2) "Human" else opponent}]")
        fun appendEvaluation(position: IntArray) {
            evaluations[position]?.let { out.append("$EVALUATION[${escape(it.toString())}]") }
        }
        appendEvaluation(positions.first())
        result?.let { out.append("RE[${escape(it)}]") }
        for ((index, move) in moves.withIndex()) {
            out.append(";${if (move.color == 1) "B" else "W"}[")
            move.point?.let { out.append('a' + it % size).append('a' + size - 1 - it / size) }
            out.append("]")
            appendEvaluation(positions[index + 1])
        }
        if (feedback.isNotEmpty() && moves.isNotEmpty()) out.append("C[${escape(feedback)}]")
        return out.append(")").toString()
    }
    internal fun rememberEvaluation(result: JSONObject, settings: JSONObject) {
        val root = result.optJSONObject("rootInfo") ?: return
        val value = root.optDouble("winrate")
        if (value !in 0.0..1.0) return
        winrates[moves.size] = value
        val engine = if (provider == "kifubara") "Kifubara" else "Read19"
        evaluations[positions.last()] = JSONObject().put("engine", engine).put("rootInfo", root)
            .put("moveInfos", result.optJSONArray("moveInfos")?.let { candidates ->
                JSONArray((0 until candidates.length()).map { i ->
                    val keys = if (i < 5) arrayOf("move", "prior", "order", "scoreLead", "winrate", "visits", "pv")
                        else arrayOf("move", "prior", "order", "scoreLead")
                    JSONObject(candidates.getJSONObject(i), keys)
                })
            })
            .put("model", result.optString("model").takeIf { it.isNotEmpty() }).put("settings", settings)
    }

    internal val winrates = mutableMapOf<Int, Double>()

    fun json(): JSONObject = JSONObject().put("id", id).put("size", size).put("human", human).put("teaching", teaching)
        .put("komi", komi).put("rules", rules.sgf).put("score", finalScore?.json() ?: JSONObject.NULL)
        .put("winrate_history", JSONObject(winrates.mapKeys { it.key.toString() }))
        .put("initial_evaluation", evaluations[positions.first()])
        .put("moves", JSONArray(moves.mapIndexed { i, move -> listOf(move.color, move.point, evaluations[positions[i + 1]]) }))
        .put("provider", provider).put("playingVisits", playingVisits).put("result", result ?: JSONObject.NULL).put("threshold", threshold).put("feedback", feedback).put("sgf", sgf())

    companion object {
        fun restore(value: JSONObject): GoGame {
            val game = GoGame(value.getInt("size"), value.getInt("human"), value.getBoolean("teaching"), value.getDouble("komi"),
                GameRules.read(value.optString("rules", "Chinese")))
            val id = value.getString("id")
            require(id.matches(Regex("[0-9a-f]{32}")))
            game.id = id
            game.provider = value.optString("provider", "cloud")
            game.playingVisits = value.optInt("playingVisits", 64).takeIf { it in listOf(16, 64) } ?: 64
            value.optJSONObject("initial_evaluation")?.let { game.evaluations[game.positions.first()] = it }
            val moves = value.getJSONArray("moves")
            for (i in 0 until moves.length()) {
                val m = moves.getJSONArray(i)
                game.play(if (m.isNull(1)) null else m.getInt(1), m.getInt(0))
                m.optJSONObject(2)?.let { game.evaluations[game.positions.last()] = it }
            }
            game.winrates.putAll(readWinrateHistory(value.optJSONObject("winrate_history"))
                .filterKeys { it <= game.moves.size })
            game.result = if (value.isNull("result")) null else value.getString("result")
            game.finalScore = value.optJSONObject("score")?.let(GameScore::restore)
            game.threshold = value.optDouble("threshold", 3.0).also { require(it.isFinite() && it in 0.0..100.0) }
            game.feedback = value.optString("feedback")
            return game
        }
    }
}

/** The same stable-snapshot handshake as the Python adapter; lifting alone never means undo. */
class PhysicalSync {
    var observed: IntArray? = null
        private set
    var ready = false
        private set
    var status = "Board unavailable"
        private set
    private var changed = 0L
    private var received = 0L
    private var armed = false
    private var target: IntArray? = null
    fun reset() { observed = null; target = null; ready = false; armed = false; status = "Board unavailable" }
    fun update(game: GoGame, physical: IntArray?, now: Long, accept: Boolean = true): Boolean {
        val position = game.board
        if (target?.contentEquals(position) != true) { target = position; armed = false; ready = false }
        if (physical == null || physical.size != position.size) { reset(); return false }
        received = now
        if (observed?.contentEquals(physical) != true) { observed = physical.copyOf(); changed = now }
        val stable = now - changed >= 350
        ready = stable && physical.contentEquals(position)
        if (ready) { armed = true; status = "Synchronized"; return false }
        status = "Correct the physical board to match the screen"
        if (stable && armed && accept && game.next == game.human && game.result == null && !game.twoPasses) {
            armed = false
            val additions = physical.indices.filter { physical[it] != 0 && physical[it] != position[it] }
            val removed = physical.indices.filter { position[it] != 0 && physical[it] != position[it] }
            if (additions.size == 1 && physical[additions[0]] == game.next) {
                try {
                    val after = game.after(additions[0])
                    require(removed.all { after[it] == 0 })
                    game.play(additions[0]); target = null
                    return true
                } catch (_: IllegalArgumentException) { status = "Illegal move; restore the previous position" }
            }
        }
        return false
    }
    fun fresh(now: Long): Boolean {
        if (now - received > 1500) { ready = false; armed = false; status = "Board unavailable: stale snapshot" }
        return ready
    }
}

internal fun boardAfterMove(size: Int, board: IntArray, point: Int, color: Int, allowSuicide: Boolean = false): IntArray {
    require(point in board.indices && board[point] == 0) { "Occupied or invalid point" }
    val position = board.copyOf()
    position[point] = color
    fun reachesLiberty(group: Set<Int>) = group.any { stone -> neighbors(size, stone).any { position[it] == 0 } }
    for (neighbor in neighbors(size, point)) if (position[neighbor] == 3 - color) {
        val group = stoneGroup(size, position, neighbor)
        if (!reachesLiberty(group)) group.forEach { position[it] = 0 }
    }
    val own = stoneGroup(size, position, point)
    if (!reachesLiberty(own)) {
        require(allowSuicide) { "Suicide is not allowed" }
        own.forEach { position[it] = 0 }
    }
    return position
}
