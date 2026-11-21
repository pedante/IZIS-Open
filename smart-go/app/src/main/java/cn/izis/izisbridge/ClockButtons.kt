package cn.izis.izisbridge

/** Each frame reports a completed short or long press. Debounce repeated frames per action. */
internal class ClockButtons {
    private val last = mutableMapOf<BoardAnalysis, Long>()
    fun action(frame: String, now: Long): BoardAnalysis? {
        val action = when (frame) {
            "~WTK#" -> BoardAnalysis.BEST
            "~WKY#" -> BoardAnalysis.POLICY
            "~BKY#" -> BoardAnalysis.QUALITY
            "~BTK#" -> BoardAnalysis.OWNERSHIP
            else -> return null
        }
        val previous = last[action]
        if (previous != null && now - previous < 350) return null
        last[action] = now
        return action
    }

    // The original white-long-only API is retained for the older board test harness.
    fun accept(frame: String, now: Long): Boolean = frame == "~WTK#" && action(frame, now) != null
}
