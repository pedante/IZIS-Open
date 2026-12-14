package cn.izis.izisbridge

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

enum class BoardAnalysis(val label: Int) {
    BEST(R.string.four_best), POLICY(R.string.policy_probability), QUALITY(R.string.searched_quality), OWNERSHIP(R.string.estimated_ownership)
}

internal val opponentStyles = linkedMapOf(
    "" to R.string.standard, "human" to R.string.human_style, "simple" to R.string.simple, "territory" to R.string.territory,
    "influence" to R.string.influence, "pro" to R.string.historical_pro, "jigo" to R.string.style_jigo
)

internal fun JSONObject.opponentName(context: android.content.Context): String {
    val strength = optString("strength")
    val label = opponentStyles[strength]?.let(context::getString) ?: if (strength == "limited") context.getString(R.string.reduced_search) else "KaTrain"
    return listOf(label, optString("rank")).filter { it.isNotBlank() }.joinToString(" · ")
}

internal fun rankNumber(value: String): Int {
    val rank = value.trim().lowercase(Locale.ROOT)
    require(rank.matches(Regex("(?:[1-9]|1[0-9]|20)k|[1-9]d"))) { "Enter a rank from 20k through 9d, e.g. 7k or 3d" }
    val number = rank.dropLast(1).toInt()
    return if (rank.endsWith("k")) number else 1 - number
}

internal fun movePoint(move: String, size: Int): Int? {
    val x = "ABCDEFGHJKLMNOPQRSTUVWXYZ".indexOf(move.firstOrNull()?.uppercaseChar() ?: ' ')
    val y = (move.drop(1).toIntOrNull() ?: 0) - 1
    return if (x in 0 until size && y in 0 until size) y * size + x else null
}

data class AnalysisMark(val point: Int, val rgb: Int, val weight: Double)

internal fun analysisMarks(mode: BoardAnalysis, result: JSONObject, size: Int, next: String, board: IntArray): List<AnalysisMark>? {
    if (mode == BoardAnalysis.QUALITY) {
        val candidates = result.optJSONArray("moveInfos") ?: return null
        return searchedMoves(candidates, size, next, board)
            .filter { it.independent && it.visits >= 2 }
            .mapNotNull { move ->
                val point = move.point ?: return@mapNotNull null
                val loss = move.loss ?: return@mapNotNull null
                AnalysisMark(point, if (loss < 1) 0x000800 else if (loss < 3) 0x040400 else 0x080000, 1 / (1 + loss))
            }
    }
    if (mode == BoardAnalysis.POLICY) {
        return policyCandidates(result, size, board)?.filter { it.point != null }?.mapIndexed { rank, candidate ->
            AnalysisMark(candidate.point!!, if (rank == 0) 0x000008 else if (rank < 3) 0x000005 else 0x000003,
                candidate.probability)
        }
    }
    val values = result.optJSONArray("ownership") ?: return null
    if (values.length() != size * size) return null
    return board.indices.mapNotNull { point ->
        val value = values.optDouble((size - 1 - point / size) * size + point % size)
        val weight = abs(value)
        if (board[point] != 0 || !value.isFinite() || weight !in .35..1.0) return@mapNotNull null
        val light = if (weight >= .67) 8 else if (weight >= .50) 5 else 3
        AnalysisMark(point, if (value > 0) light shl 8 else light * 0x010101, weight)
    }
}

internal fun winrateText(result: JSONObject): String {
    val root = result.optJSONObject("rootInfo")
    val black = root?.optDouble("winrate") ?: Double.NaN
    val score = root?.optDouble("scoreLead") ?: Double.NaN
    val winrate = if (black in 0.0..1.0) "Black %.1f%% · White %.1f%%".format(black * 100, (1 - black) * 100) else "Win probability unavailable"
    return winrate + if (score.isFinite()) "\nEstimated score lead: " +
        if (score == 0.0) "Even" else "%s +%.1f".format(if (score > 0) "Black" else "White", abs(score))
        else "\nEstimated score lead unavailable"
}

internal data class PolicyCandidate(val point: Int?, val probability: Double)

internal fun policyCandidates(result: JSONObject, size: Int, board: IntArray): List<PolicyCandidate>? {
    val values = result.optJSONArray("policy") ?: return null
    if (values.length() != size * size + 1) return null
    val placements = board.indices.mapNotNull { point ->
        val probability = values.optDouble((size - 1 - point / size) * size + point % size)
        if (board[point] == 0 && probability.isFinite() && probability in 0.0..1.0 && probability > 0)
            PolicyCandidate(point, probability) else null
    }.sortedByDescending { it.probability }.take(4)
    val pass = values.optDouble(size * size)
    return if (pass.isFinite() && pass in 0.0..1.0) placements + PolicyCandidate(null, pass) else placements
}

internal data class SearchedMove(val gtp: String, val point: Int?, val score: Double?, val winrate: Double?,
    val visits: Int, val independent: Boolean, val loss: Double? = null)

internal fun readWinrateHistory(value: JSONObject?): Map<Int, Double> {
    if (value == null) return emptyMap()
    return value.keys().asSequence().mapNotNull { key ->
        val move = key.toIntOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
        value.optDouble(key).takeIf { it in 0.0..1.0 }?.let { move to it }
    }.toMap()
}

internal fun searchedMoves(result: JSONArray?, size: Int, next: String, board: IntArray): List<SearchedMove> {
    if (result == null) return emptyList()
    val moves = (0 until result.length()).mapNotNull { index ->
        val entry = result.optJSONObject(index) ?: return@mapNotNull null
        val name = entry.optString("move")
        val point = movePoint(name, size)
        if (point == null && !name.equals("pass", true) || point != null && board[point] != 0) return@mapNotNull null
        val visits = entry.optInt("visits")
        val independent = entry.isNull("isSymmetryOf")
        val score = entry.optDouble("scoreLead").takeIf { it.isFinite() && (visits > 0 || !independent) }
        val winrate = entry.optDouble("winrate").takeIf { it in 0.0..1.0 && (visits > 0 || !independent) }
        SearchedMove(name, point, score, winrate, visits, independent)
    }
    val sign = if (next == "W") -1 else 1
    val searched = moves.filter { it.independent && it.score != null }
    val reference = searched.filter { it.visits >= 2 }.ifEmpty { searched }
    val best = reference.mapNotNull { it.score?.times(sign) }.maxOrNull()
    return moves.map { move ->
        move.copy(loss = move.score?.let { score -> best?.let { (it - score * sign).coerceAtLeast(0.0) } })
    }
}

internal fun formatPoints(value: Double) = java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

internal fun android.content.Context.scoreLeadText(value: Double): String = if (value == 0.0) getString(R.string.even_position)
    else "${getString(if (value > 0) R.string.black_detail else R.string.white_detail)} +${"%.1f".format(Locale.ROOT, abs(value))}"
