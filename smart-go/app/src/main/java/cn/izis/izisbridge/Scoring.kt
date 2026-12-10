package cn.izis.izisbridge

import org.json.JSONObject
import java.math.BigDecimal

enum class GameRules(val sgf: String, val engine: String, val defaultKomi: Double) {
    JAPANESE("Japanese", "japanese", 6.5),
    CHINESE("Chinese", "chinese-ogs", 7.5);

    companion object {
        fun read(value: String): GameRules = when (value.lowercase(java.util.Locale.ROOT)) {
            "japanese", "jp" -> JAPANESE
            "chinese", "chinese-ogs", "cn" -> CHINESE
            else -> throw IllegalArgumentException("Unsupported Go rules")
        }
    }
}

data class SideScore(val stones: Int, val territory: Int, val captured: Int, val dead: Int, val komi: Double) {
    fun total(rules: GameRules): Double =
        territory + (if (rules == GameRules.CHINESE) stones else captured + dead) + komi

    fun json() = JSONObject().put("stones", stones).put("territory", territory)
        .put("captured", captured).put("dead", dead).put("komi", komi)
}

data class GameScore(val rules: GameRules, val black: SideScore, val white: SideScore) {
    val lead get() =
        BigDecimal.valueOf(black.copy(komi = 0.0).total(rules) - white.copy(komi = 0.0).total(rules))
            .add(BigDecimal.valueOf(black.komi)).subtract(BigDecimal.valueOf(white.komi))
    val result: String get() {
        val sign = lead.signum()
        return if (sign == 0) "0" else (if (sign > 0) "B+" else "W+") + lead.abs().stripTrailingZeros().toPlainString()
    }

    fun json() = JSONObject().put("rules", rules.sgf).put("black", black.json()).put("white", white.json())

    companion object {
        fun restore(data: JSONObject): GameScore {
            fun side(key: String) = data.getJSONObject(key).let {
                SideScore(it.getInt("stones"), it.getInt("territory"), it.getInt("captured"),
                    it.getInt("dead"), it.getDouble("komi"))
            }
            return GameScore(GameRules.read(data.getString("rules")), side("black"), side("white"))
        }
    }
}

internal fun neighbors(size: Int, point: Int): List<Int> = listOfNotNull(
    (point - 1).takeIf { point % size > 0 }, (point + 1).takeIf { point % size < size - 1 },
    (point - size).takeIf { point >= size }, (point + size).takeIf { point < size * (size - 1) })

internal fun stoneGroup(size: Int, board: IntArray, start: Int): Set<Int> {
    val found = mutableSetOf(start)
    val queue = java.util.ArrayDeque<Int>().apply { add(start) }
    while (queue.isNotEmpty()) for (point in neighbors(size, queue.removeFirst())) {
        if (board[point] == board[start] && found.add(point)) queue.add(point)
    }
    return found
}

internal fun scorePosition(size: Int, board: IntArray, rules: GameRules, komi: Double,
    captures: IntArray, dead: Set<Int>, neutral: Set<Int>, ownership: IntArray = IntArray(board.size)): GameScore {
    ownership.fill(0)
    require(dead.all { it in board.indices && board[it] != 0 && stoneGroup(size, board, it).all(dead::contains) }) {
        "Mark complete dead groups"
    }
    val position = board.copyOf()
    dead.forEach { position[it] = 0 }
    require(neutral.all { it in position.indices && position[it] == 0 }) { "Mark empty regions as neutral" }
    val territory = IntArray(3)
    val visited = mutableSetOf<Int>()
    for (point in position.indices) if (position[point] == 0 && point !in visited) {
        val region = stoneGroup(size, position, point)
        visited.addAll(region)
        if (region.any(neutral::contains)) continue
        val owners = region.flatMap { neighbors(size, it) }.map { position[it] }.filter { it != 0 }.toSet()
        if (owners.size == 1) {
            val owner = owners.single()
            territory[owner] += region.size
            region.forEach { ownership[it] = owner }
        }
    }
    fun side(color: Int) = SideScore(position.count { it == color }, territory[color], captures[color],
        dead.count { board[it] == 3 - color }, if (color == 2) komi else 0.0)
    return GameScore(rules, side(1), side(2))
}
