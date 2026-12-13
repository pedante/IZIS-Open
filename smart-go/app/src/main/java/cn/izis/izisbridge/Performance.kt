package cn.izis.izisbridge

import kotlin.math.pow

internal val lossLevels = listOf(12.0, 6.0, 3.0, 1.5, 0.5, 0.0)

internal data class MoveReview(val before: StudyNode, val number: Int, val move: GoMove, val played: String,
    val evaluation: StudyEvaluation, val loss: Double, val weight: Double?, val top: Boolean?,
    val topFive: Boolean?, val approved: Boolean?, val winChange: Double?, val realized: Double?) {
    val level get() = lossLevels.first { loss >= it }
}

internal fun accuracy(moves: List<MoveReview>): Double? {
    if (moves.isEmpty() || moves.any { it.weight == null }) return null
    return 100 * .75.pow(moves.sumOf { it.loss * it.weight!! } / moves.sumOf { it.weight!! })
}

internal fun StudyEvaluation.sourceKey(): String {
    val settings = result.optJSONObject("settings")
    return listOf(engine, result.optString("model"), settings?.optInt("maxVisits")?.takeIf { it > 0 }?.let { "$it visits" },
        settings?.optString("rules"), settings?.optString("komi"), settings?.optString("humanRank"))
        .filterNot { it.isNullOrBlank() }.joinToString(" · ")
}

// KaTrain core.ai.game_report, core.game_node.points_lost and parent_realized_points_lost.
internal fun reviewedMoves(game: StudyGame, line: List<StudyNode>, evaluations: Map<StudyNode, StudyEvaluation>): List<MoveReview> {
    fun score(n: StudyNode?) = evaluations[n]?.result?.optJSONObject("rootInfo")
        ?.optDouble("scoreLead")?.takeIf(Double::isFinite)
    var number = 0
    return line.mapIndexedNotNull { i, node ->
        val move = game.move(node) ?: return@mapIndexedNotNull null
        number++
        val before = node.parent ?: return@mapIndexedNotNull null
        val evaluation = evaluations[before] ?: return@mapIndexedNotNull null
        if (evaluation.sourceKey() != evaluations[node]?.sourceKey()) return@mapIndexedNotNull null
        val start = score(before) ?: return@mapIndexedNotNull null
        val end = score(node) ?: return@mapIndexedNotNull null
        val sign = if (move.color == 1) 1 else -1
        val loss = (sign * (start - end)).coerceAtLeast(0.0)
        val played = game.coordinate(move.point)
        val infos = evaluation.result.optJSONArray("moveInfos")
        val candidates = (0 until (infos?.length() ?: 0)).mapNotNull { infos?.optJSONObject(it) }
            .filter { it.optInt("order", 999) < 999 && it.has("prior") && it.optDouble("scoreLead").isFinite() }
        fun candidateLoss(i: org.json.JSONObject) = sign * (start - i.getDouble("scoreLead"))
        val complexity = candidates.sumOf { candidateLoss(it).coerceAtLeast(0.0) * it.optDouble("prior", 0.0) } /
            candidates.sumOf { it.optDouble("prior", 0.0) }.coerceAtLeast(1e-6)
        val best = candidates.firstOrNull { it.optInt("order") == 0 }
        val next = line.getOrNull(i + 1)?.takeIf { it.parent === node && game.move(it)?.color == 3 - move.color &&
            evaluations[it]?.sourceKey() == evaluation.sourceKey() }
        fun win(n: StudyNode) = evaluations[n]?.result?.optJSONObject("rootInfo")?.optDouble("winrate") ?: Double.NaN
        MoveReview(before, number, move, played, evaluation, loss,
            best?.let { maxOf(complexity, loss / 4).coerceIn(.05, 1.0) },
            best?.optString("move")?.equals(played, true),
            best?.let { candidates.any { it.optInt("order") < 5 && it.optString("move").equals(played, true) } },
            best?.let {
                candidates.any { it.optString("move").equals(played, true) &&
                    (it.optInt("order") == 0 || it.optInt("order") < 5 && candidateLoss(it) < .5) }
            }, (sign * (win(node) - win(before)) * 100).takeIf(Double::isFinite),
            score(next)?.let { sign * (start - it) })
    }
}
