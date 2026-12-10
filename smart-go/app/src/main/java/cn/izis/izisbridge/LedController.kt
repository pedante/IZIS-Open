package cn.izis.izisbridge

import java.util.Locale

internal fun stoneLedRgb(color: Int) = if (color == 1) 0x000800 else 0x080808

/** Only acknowledged batches enter the displayed pattern. Changes coalesce while a write is pending. */
internal class LedController(private val send: (String) -> Unit, private val report: (String) -> Unit) {
    companion object {
        const val GREEN = "r000g008b000"
        const val RED = "r008g000b000"
        const val WHITE = "r008g008b008"
        const val OFF = "r000g000b000"
        private val single = Regex("~SHP([0-9]{3}),(r[0-9]{3}g[0-9]{3}b[0-9]{3}),1#")
        private val palette = setOf(0x000800, 0x080000, 0x080808, 0x040400, 0x000500,
            0x000300, 0x050505, 0x030303, 0x000008, 0x000005, 0x000003)
            .flatMap { rgb -> listOf(3, 6, 8).map { color(rgb, it) } }.toSet() + OFF
        fun color(rgb: Int, brightness: Int): String {
            require(brightness in 1..8 && (0..2).all { (rgb shr (it * 8) and 255) <= 8 })
            fun channel(shift: Int) = (rgb shr shift and 255).let { if (it == 0) 0 else ((it * brightness + 4) / 8).coerceAtLeast(1) }
            return String.format(Locale.ROOT, "r%03dg%03db%03d", channel(16), channel(8), channel(0))
        }
        private val correctionColors = listOf(3, 6, 8).flatMap {
            listOf(color(0x080000, it), color(0x000800, it), color(0x080808, it))
        } + OFF
        private fun redOnly(rgb: String) = rgb != OFF && rgb.endsWith("g000b000")
        private const val PAD = "001r000g000b000"
        private val slot = Regex("([A-D])([0-9]{3})(r[0-9]{3}g[0-9]{3}b[0-9]{3})")
        @JvmStatic fun allowed(command: String): Boolean {
            if (command in setOf("~RGC#", "~STA#", "~BOD19#", "~LED10#", "~LED11#", "~LED21#")) return true
            single.matchEntire(command)?.let { return it.groupValues[1].toInt() in 1..361 &&
                it.groupValues[2] in correctionColors }
            if (command.length != 71 || !command.startsWith("~HOT") || !command.endsWith("#")) return false
            val count = command[69].digitToIntOrNull() ?: return false
            if (count !in 1..4) return false
            val points = linkedMapOf<Int, String>()
            for (m in slot.findAll(command).take(count)) {
                val point = m.groupValues[2].toInt()
                val rgb = m.groupValues[3]
                if (point !in 1..361 || rgb !in palette) return false
                points[point] = rgb
            }
            return points.size == count && batch(points) == command
        }
        fun batch(points: Map<Int, String>): String {
            require(points.size in 1..4)
            return buildString {
                append("~HOT")
                val entries = points.entries.toList()
                for (i in 0..3) {
                    append("ABCD"[i])
                    val entry = entries.getOrNull(i)
                    if (entry == null) append(PAD) else {
                        require(entry.key in 1..361 && entry.value in palette)
                        append(String.format(Locale.ROOT, "%03d", entry.key)).append(entry.value)
                    }
                }
                append("N").append(points.size).append("#")
            }
        }
    }
    private var wanted = emptyMap<Int, String>()
    private val shown = mutableMapOf<Int, String>()
    private var pending: Map<Int, String>? = null
    private var expected = ""
    private var move: Pair<Int, String>? = null
    private var shownMove: Pair<Int, String>? = null
    private var showUnderStone = false
    private var deadline = 0L
    private var unknown = false
    private var failed = false
    private var clearAttempts = 0
    private var reviewPattern = false
    private var wantedTurn = 0
    private var shownTurn = 0
    private var sentTurn = 0
    private var turnFailed = false
    fun display(pattern: Map<Int, String>, indicator: Pair<Int, String>? = null, allowOccupied: Boolean = false,
                turn: Int = 0, review: Boolean = false) {
        if (reviewPattern && wanted.any { (point, rgb) -> pattern[point] != rgb }) clearDisplay()
        wanted = pattern
        move = indicator
        showUnderStone = allowOccupied
        wantedTurn = turn
        reviewPattern = review
    }
    fun clean() = !unknown && !failed && shown.isEmpty() && shownMove == null && pending == null &&
        shownTurn == 0 && !turnFailed
    fun lost(reason: String) {
        failed = true; pending = null; unknown = true
        report("LED cleanup unconfirmed — $reason")
    }
    fun cleanup() {
        if (pending != null && expected == "~LOS#" && sentTurn != 0) shownTurn = sentTurn
        pending = null
        turnFailed = false
        clearDisplay()
    }
    fun clearDisplay() {
        wanted = emptyMap()
        move = null
        wantedTurn = 0
        reviewPattern = false
        failed = false
        unknown = true
        clearAttempts = 2
    }
    fun receive(frame: String) {
        val sent = pending ?: return
        if (frame != expected) return
        when (frame) {
            "~LOS#" -> shownTurn = sentTurn
            "~ALC#" -> {
                shown.clear(); shownMove = null; unknown = false; clearAttempts = 0
                if (shownTurn != 0) shownTurn = -1
            }
            "~HSM#" -> sent.forEach { (point, rgb) ->
                if (rgb == OFF) shown.remove(point) else shown[point] = rgb
            }
            "~HCS#" -> {
                val (point, rgb) = sent.entries.single()
                if (rgb == OFF && shown[point]?.let(::redOnly) == true) shown.remove(point)
                shownMove = if (rgb == OFF) null else point to rgb
            }
        }
        pending = null
        report("ack=$frame")
    }
    fun tick(now: Long, board: IntArray? = null) {
        if (failed) return
        if (pending != null) {
            if (now < deadline) return
            if (expected == "~LOS#") {
                turnFailed = true
                if (sentTurn != 0) shownTurn = sentTurn
                pending = null
                report("Turn indicator acknowledgment missing")
            } else if (clearAttempts == 0) { lost("missing $expected"); return }
            report("retry missing $expected")
        }
        val next: Map<Int, String>
        val command: String
        if (unknown) {
            next = emptyMap()
            expected = "~ALC#"
            command = "~RGC#"
            if (clearAttempts > 0) clearAttempts--
        } else if (!turnFailed && wantedTurn != shownTurn) {
            next = emptyMap()
            expected = "~LOS#"
            sentTurn = wantedTurn
            command = when (sentTurn) { 1 -> "~LED11#"; 2 -> "~LED21#"; else -> "~LED10#" }
        } else {
            val removedSuggestion = shown.entries.firstOrNull { (point, rgb) -> redOnly(rgb) && point !in wanted }
            val updates = shown.filter { (point, rgb) -> !redOnly(rgb) && point !in wanted }.mapValues { OFF } +
                wanted.filter { (point, rgb) -> shown[point] != rgb }
            if (removedSuggestion == null && updates.isNotEmpty()) {
                next = updates.entries.take(4).associate { it.toPair() }
                expected = "~HSM#"
                command = batch(next)
            } else {
                // A targeted OFF also clears the previous SHP light. Restore any still-needed move after the suggestions.
                val (point, rgb) = if (removedSuggestion != null) removedSuggestion.key to OFF else {
                    val visibleMove = move?.takeIf { showUnderStone || board == null || board[361 - it.first] == 0 }
                    if (visibleMove == shownMove) return
                    shownMove?.let { it.first to OFF } ?: visibleMove ?: return
                }
                next = mapOf(point to rgb)
                expected = "~HCS#"
                command = String.format(Locale.ROOT, "~SHP%03d,%s,1#", point, rgb)
            }
        }
        pending = next
        deadline = now + 3000
        send(command)
    }
}
