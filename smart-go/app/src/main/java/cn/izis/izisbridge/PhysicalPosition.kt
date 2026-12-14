package cn.izis.izisbridge

data class PhysicalMove(val point: Int, val prisoners: Set<Int>)

data class BoardInstruction(val message: Int, val point: String = "", val color: Int = 0)

/** A and P stay separate; Q is only a candidate until the selected controller accepts it. */
class PhysicalPosition {
    var accepted = IntArray(361)
        private set
    var observed: IntArray? = null
        private set
    private var identity = ""
    private var changed = 0L
    private var received = 0L
    private var armed = false
    private var allowFastReply = false
    private var unseenOpponentPoint: Int? = null
    private var submittedStone: Pair<Int, Int>? = null
    private val correctionPoints = mutableSetOf<Int>()
    fun reset() { observed = null; armed = false; allowFastReply = false; submittedStone = null }
    fun accept(board: IntArray, revision: String, opponentPoint: Int? = null) {
        require(board.size == 361 && board.all { it in 0..2 })
        if (identity != revision || !accepted.contentEquals(board)) {
            // A stable reply can follow an observed AI stone without waiting for a matching frame.
            allowFastReply = armed && observed?.contentEquals(accepted) == true &&
                opponentPoint != null && opponentPoint in accepted.indices &&
                accepted[opponentPoint] == 0 && board[opponentPoint] != 0
            unseenOpponentPoint = opponentPoint.takeIf { allowFastReply }
            accepted = board.copyOf(); identity = revision; armed = false
            submittedStone = null
            correctionPoints.clear()
            observed?.let { physical ->
                correctionPoints.addAll(board.indices.filter { board[it] != 0 && physical[it] != board[it] })
            }
        }
    }
    fun observe(board: IntArray?, now: Long) {
        if (board == null || board.size != 361 || board.any { it !in 0..2 }) { reset(); return }
        if (observed?.contentEquals(board) != true) changed = now
        observed = board.copyOf(); received = now
        if (unseenOpponentPoint?.let { board[it] == accepted[it] } == true) unseenOpponentPoint = null
        if (submittedStone?.let { (point, color) -> board[point] != color } == true) submittedStone = null
        correctionPoints.addAll(accepted.indices.filter { accepted[it] != 0 && board[it] != accepted[it] })
        if (stable(now)) correctionPoints.removeAll { board[it] == accepted[it] }
        if (ready(now)) armed = true
    }
    fun stable(now: Long) = observed != null && now - received <= 30_000 && now - changed >= 600
    fun ready(now: Long) = stable(now) && observed!!.contentEquals(accepted)
    fun corrections(size: Int, allowedMissing: Set<Int> = emptySet()): Map<Int, Int> {
        val physical = observed ?: return emptyMap()
        return (0 until size * size).mapNotNull { p ->
            val full = BoardPosition.fullPoint(p, size)
            if (p in allowedMissing && (physical[full] == 0 || physical[full] == accepted[full])) null
            else if (accepted[full] != 0 && (full in correctionPoints || physical[full] != accepted[full])) p to accepted[full]
            else null
        }.toMap()
    }
    fun differs() = correctionPoints.isNotEmpty() || observed?.contentEquals(accepted) == false
    fun guidance(size: Int, replyColor: Int? = null, automatic: Boolean = true, move: PhysicalMove? = null): List<BoardInstruction> {
        val physical = observed ?: return listOf(BoardInstruction(R.string.no_fresh_position))
        val reply = move?.point ?: replyColor?.let { onePlacement(it, size, physical) }
        val prisoners = move?.prisoners.orEmpty()
        if (reply != null && hasAcceptedStones(physical, size, prisoners) &&
            onePlacement(physical[BoardPosition.fullPoint(reply, size)], size, physical) == reply) {
            val coordinate = "${"ABCDEFGHJKLMNOPQRST"[reply % size]}${reply / size + 1}"
            return listOf(when {
                move == null && !armed && !allowFastReply -> BoardInstruction(R.string.lift_stone, coordinate)
                automatic -> BoardInstruction(R.string.checking_your_move)
                else -> BoardInstruction(R.string.confirm_at, coordinate)
            })
        }
        return (0 until size * size).mapNotNull { p ->
            val full = BoardPosition.fullPoint(p, size)
            val expected = accepted[full]
            val actual = physical[full]
            val point = "${"ABCDEFGHJKLMNOPQRST"[p % size]}${p / size + 1}"
            when {
                expected == actual -> null
                p == move?.point || actual == 0 && p in prisoners -> null
                expected == 0 -> BoardInstruction(R.string.extra_stone, point)
                actual == 0 -> BoardInstruction(R.string.restore_stone, point, expected)
                else -> BoardInstruction(R.string.replace_stone_at_with, point, expected)
            }
        }
    }
    fun proposal(color: Int, size: Int, now: Long, correction: Boolean = false, allowRemoved: Boolean = false,
        prisoners: Set<Int> = emptySet()): Int? {
        if (!stable(now)) return null
        val physical = observed ?: return null
        // Only the game controller can decide which of these removals are legal captures.
        if ((!allowRemoved || !armed && !correction) && !hasAcceptedStones(physical, size, prisoners)) return null
        return provisionalPoint(color, size, correction)
    }

    fun provisionalPoint(color: Int, size: Int, correction: Boolean = false): Int? {
        val physical = observed ?: return null
        if (!armed && !correction && !(allowFastReply && unseenOpponentPoint == null)) return null
        val point = onePlacement(color, size, physical) ?: return null
        return point.takeUnless { BoardPosition.fullPoint(it, size) == submittedStone?.first }
    }

    fun preview(point: Int, color: Int, size: Int, predict: () -> IntArray): PhysicalMove? {
        val full = BoardPosition.fullPoint(point, size)
        if (accepted[full] != 0 || observed?.get(full) != color) return null
        val after = try { predict() } catch (_: IllegalArgumentException) { return null }
        val prisoners = after.indices.filterTo(mutableSetOf()) {
            accepted[BoardPosition.fullPoint(it, size)] != 0 && after[it] == 0
        }
        return PhysicalMove(point, prisoners)
    }

    fun matchesMove(color: Int, size: Int, point: Int, prisoners: Set<Int>): Boolean {
        val physical = observed ?: return false
        return onePlacement(color, size, physical) == point && hasAcceptedStones(physical, size, prisoners)
    }

    private fun onePlacement(color: Int, size: Int, physical: IntArray): Int? {
        val added = physical.indices.filter { physical[it] != 0 && physical[it] != accepted[it] }
        if (added.size != 1) return null
        val full = added.single()
        if (physical[full] != color || accepted[full] != 0) return null
        return (0 until size * size).firstOrNull { BoardPosition.fullPoint(it, size) == full }
    }
    private fun hasAcceptedStones(physical: IntArray, size: Int = 19, prisoners: Set<Int> = emptySet()): Boolean {
        val allowed = prisoners.map { BoardPosition.fullPoint(it, size) }.toSet()
        return physical.indices.all { accepted[it] == 0 || physical[it] == accepted[it] || physical[it] == 0 && it in allowed }
    }

    fun submitted(point: Int? = null, size: Int = 19) {
        if (point != null) {
            val full = BoardPosition.fullPoint(point, size)
            observed?.let { submittedStone = full to it[full] }
        }
        armed = false; allowFastReply = false
    }
}
