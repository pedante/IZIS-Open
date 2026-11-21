package cn.izis.izisbridge

import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

enum class BoardAnalysis(val label: String) {
    BEST("Four best moves"), POLICY("Policy probability"), QUALITY("Searched move quality"), OWNERSHIP("Estimated ownership")
}

internal fun rankNumber(value: String): Int {
    val rank = value.trim().lowercase(Locale.ROOT)
    require(rank.matches(Regex("(?:[1-9]|1[0-9]|20)k|[1-9]d"))) { "Enter a rank from 20k through 9d, e.g. 7k or 3d" }
    val number = rank.dropLast(1).toInt()
    return if (rank.endsWith("k")) number else 1 - number
}

internal fun movePoint(move: String, size: Int): Int? {
    val x = "ABCDEFGHJKLMNOPQRST".indexOf(move.firstOrNull() ?: ' ')
    val y = (move.drop(1).toIntOrNull() ?: 0) - 1
    return if (x in 0 until size && y in 0 until size) y * size + x else null
}

data class AnalysisMark(val point: Int, val rgb: Int, val weight: Double)

internal fun analysisMarks(mode: BoardAnalysis, result: JSONObject, size: Int, next: String, board: IntArray): List<AnalysisMark>? {
    if (mode == BoardAnalysis.QUALITY) {
        val candidates = result.optJSONArray("moveInfos") ?: return null
        val searched = (0 until candidates.length()).mapNotNull { i ->
            val candidate = candidates.optJSONObject(i) ?: return@mapNotNull null
            val point = movePoint(candidate.optString("move"), size) ?: return@mapNotNull null
            val score = candidate.optDouble("scoreLead") * if (next == "W") -1 else 1
            if (candidate.optInt("visits") >= 2 && score.isFinite() && board[point] == 0) point to score else null
        }
        val best = searched.maxOfOrNull { it.second } ?: return emptyList()
        return searched.map { (point, score) ->
            val loss = best - score
            AnalysisMark(point, if (loss < 1) 0x000800 else if (loss < 3) 0x040400 else 0x080000, 1 / (1 + loss))
        }
    }
    val ownership = mode == BoardAnalysis.OWNERSHIP
    val values = result.optJSONArray(if (ownership) "ownership" else "policy") ?: return null
    if (values.length() != size * size + if (ownership) 0 else 1) return null
    val marks = board.indices.mapNotNull { p ->
        val value = values.optDouble((size - 1 - p / size) * size + p % size)
        if (board[p] != 0 || !value.isFinite() || if (ownership) abs(value) < 0.35 else value <= 0) null
        else AnalysisMark(p, if (ownership) { if (value > 0) 0x000800 else 0x080808 } else 0x000008, abs(value))
    }
    val peak = if (ownership) 1.0 else marks.maxOfOrNull { it.weight } ?: 1.0
    return marks.map { mark ->
        val intensity = if (mark.weight / peak >= .67) 8 else if (mark.weight / peak >= .33) 5 else 3
        mark.copy(rgb = when (mark.rgb) {
            0x000800 -> intensity shl 8
            0x080808 -> intensity * 0x010101
            else -> intensity
        })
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
