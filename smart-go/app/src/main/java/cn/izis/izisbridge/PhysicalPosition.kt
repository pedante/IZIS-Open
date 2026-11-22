package cn.izis.izisbridge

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
    private val correctionPoints = mutableSetOf<Int>()
    fun reset() { observed = null; armed = false; allowFastReply = false }
    fun accept(board: IntArray, revision: String, opponentPoint: Int? = null) {
        require(board.size == 361 && board.all { it in 0..2 })
        if (identity != revision || !accepted.contentEquals(board)) {
            // The previous turn was synchronized. A stable frame can confirm the AI stone
            // and the human reply together if every stone in the new target is present.
            allowFastReply = armed && observed?.contentEquals(accepted) == true &&
                opponentPoint != null && opponentPoint in accepted.indices &&
                accepted[opponentPoint] == 0 && board[opponentPoint] != 0
            accepted = board.copyOf(); identity = revision; armed = false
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
            if (!(p in allowedMissing && physical[full] == 0) && accepted[full] != 0 && (full in correctionPoints || physical[full] != accepted[full])) p to accepted[full] else null
        }.toMap()
    }
    fun differs() = correctionPoints.isNotEmpty() || observed?.contentEquals(accepted) == false
    fun guidance(size: Int, replyColor: Int? = null, automatic: Boolean = true): String {
        val physical = observed ?: return "No fresh physical position"
        val reply = replyColor?.let { onePlacement(it, size, physical) }
        if (reply != null && hasAcceptedStones(physical)) {
            val coordinate = "${"ABCDEFGHJKLMNOPQRST"[reply % size]}${reply / size + 1}"
            return when {
                !armed && !allowFastReply -> "Lift the stone at $coordinate, wait for the board to match, then replay it"
                automatic -> "Checking your move…"
                else -> "Choose Confirm move to play $coordinate"
            }
        }
        return (0 until size * size).mapNotNull { p ->
            val full = BoardPosition.fullPoint(p, size)
            val expected = accepted[full]
            val actual = physical[full]
            val point = "${"ABCDEFGHJKLMNOPQRST"[p % size]}${p / size + 1}"
            val color = if (expected == 1) "black" else "white"
            when {
                expected == actual -> null
                expected == 0 -> "Remove extra stone at $point"
                actual == 0 -> "Place or restore $color at $point"
                else -> "Replace stone at $point with $color"
            }
        }.joinToString("\n")
    }
    fun proposal(color: Int, size: Int, now: Long, correction: Boolean = false, allowRemoved: Boolean = false): Int? {
        if (!stable(now)) return null
        val physical = observed ?: return null
        val matches = hasAcceptedStones(physical)
        if (!armed && !correction && !(allowFastReply && matches)) return null
        // Only the game controller can decide which of these removals are legal captures.
        if (!allowRemoved && !matches) return null
        return onePlacement(color, size, physical)
    }

    fun provisionalPoint(color: Int, size: Int): Int? =
        if (armed) observed?.let { onePlacement(color, size, it) } else null

    private fun onePlacement(color: Int, size: Int, physical: IntArray): Int? {
        val added = physical.indices.filter { physical[it] != 0 && physical[it] != accepted[it] }
        if (added.size != 1) return null
        val full = added.single()
        if (physical[full] != color || accepted[full] != 0) return null
        return (0 until size * size).firstOrNull { BoardPosition.fullPoint(it, size) == full }
    }
    private fun hasAcceptedStones(physical: IntArray) =
        physical.indices.all { accepted[it] == 0 || physical[it] == accepted[it] }

    fun submitted() { armed = false; allowFastReply = false }
}
