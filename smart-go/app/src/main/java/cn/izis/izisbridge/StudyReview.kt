package cn.izis.izisbridge

import android.os.SystemClock
import org.json.JSONArray

internal enum class ReviewMode(val label: String) { BROWSE("Browse"), GUIDED("Guided"), GUESS("Guess") }
internal const val REVIEW_OPTION_LEDS = 12

internal class StudyReview(val entry: LibraryGame, private val library: StudyLibrary) {
    val game = StudyGame(readSgf(requireNotNull(entry.game).root.sgf()).single())
    var node = game.node(savedPath(entry))
        private set
    var position = game.position(node)
        private set
    var mode = if (game.size in listOf(9, 13, 19)) ReviewMode.GUIDED else ReviewMode.BROWSE
    var physical = mode != ReviewMode.BROWSE
    var occupancy = false
    var hint = false
    var showAI = false
    var analysisLayer = BoardAnalysis.BEST
    var pickedCandidate: Int? = null
    var optionLights: List<AnalysisMark> = emptyList()
    var optionOverlayActive = false
    var ledPage = 0
    var playingAgainstAi = false
    var feedback = ""
    private val drafts = linkedSetOf<StudyNode>()
    val hasDrafts get() = drafts.isNotEmpty()
    val temporary get() = node.ancestors().firstOrNull(drafts::contains)
    val insideTemporary get() = temporary != null
    fun isDraft(node: StudyNode) = node.ancestors().any(drafts::contains)
    fun savedSgf() = game.root.sgf(drafts)
    fun persistTree() = library.saveTree(entry, game.root, drafts)
    val children get() = node.children
    val next get() = chosen[node]?.takeIf { it in children } ?: children.firstOrNull()
    private val chosen = mutableMapOf<StudyNode, StudyNode>()
    fun aiGameOver(origin: StudyNode): Boolean = node.parent != null && node.parent !== origin &&
        game.move(node)?.let { it.point == null } == true &&
        game.move(requireNotNull(node.parent))?.let { it.point == null } == true
    val guidedMove: GoMove?
        get() = when {
            playingAgainstAi -> null
            pickedCandidate != null -> GoMove(position.next, pickedCandidate)
            mode == ReviewMode.GUESS && !hint -> null
            else -> next?.let(game::move)
        }
    private val sync = PhysicalPosition()
    private var synchronized = false
    private var colorConfirmed = false
    private var turn = 0
    private var target = IntArray(361)
    private var previous = IntArray(361)
    private var colorChecks = mutableSetOf<Int>()
    private val supportedSize get() = game.size in listOf(9, 13, 19)
    val physicalReady get() = synchronized && sync.ready(SystemClock.elapsedRealtime())
    var physicalMessage = ""
        private set
    var correctionText = ""
        private set
    val observed get() = sync.observed
    var inputLocked = false

    init { syncTarget() }

    fun routing(value: Boolean, occupancyOnly: Boolean = occupancy) {
        require(!value || supportedSize) { "Physical review supports 9×9, 13×13 and 19×19" }
        if (physical == value && occupancy == occupancyOnly) return
        physical = value
        occupancy = occupancyOnly
        resetSensors()
    }

    fun resetSensors() {
        sync.reset()
        syncTarget()
        if (supportedSize && occupancy) colorChecks.addAll(target.indices.filter { target[it] != 0 })
        synchronized = false
        colorConfirmed = false
        physicalMessage = ""
        correctionText = ""
    }

    private fun syncTarget() {
        if (!supportedSize) return
        previous = target
        target = IntArray(361)
        position.board.forEachIndexed { i, color -> target[BoardPosition.fullPoint(i, game.size)] = color }
        colorChecks.retainAll(target.indices.filter { target[it] != 0 }.toSet())
        colorChecks.addAll(target.indices.filter { previous[it] != target[it] && target[it] != 0 })
        val sensorTarget = if (occupancy) IntArray(361) { if (target[it] == 0) 0 else 1 } else target
        sync.accept(sensorTarget, (++turn).toString())
        synchronized = false
        colorConfirmed = false
    }

    fun go(destination: StudyNode) {
        if (destination === node) return
        val nextPosition = game.position(destination)
        destination.ancestors().zipWithNext().forEach { (a, b) -> chosen[a] = b }
        node = destination
        position = nextPosition
        hint = false
        pickedCandidate = null
        optionLights = emptyList()
        optionOverlayActive = false
        ledPage = 0
        feedback = ""
        syncTarget()
        remember()
    }

    fun remember() {
        if (!insideTemporary && savedPath(entry) != node.path()) {
            if (entry.source == LibrarySource.JOSEKIPEDIA) persistTree()
            library.update(entry, "position", JSONArray(node.path()))
        }
    }

    fun play(point: Int?, forceVariation: Boolean = false) {
        val move = GoMove(position.next, point)
        game.legal(position, move)
        val existing = if (forceVariation) null else children.firstOrNull { game.move(it) == move }
        if (existing != null) {
            val original = existing === children.firstOrNull() && existing[PERSONAL].isEmpty()
            go(existing)
            feedback = when {
                existing[JOSEKI].isNotEmpty() -> "Josekipedia continuation" + (josekiClass(existing)?.let { " · $it" } ?: "")
                original -> "Matches the original move"
                else -> "Matches an existing variation"
            }
        } else {
            val child = game.add(node, move)
            if (!insideTemporary) drafts.add(child)
            go(child)
            feedback = "Personal variation"
        }
    }

    fun resolve(save: Boolean) {
        if (!hasDrafts) return
        if (save) library.saveTree(entry, game.root, null)
        else {
            val resume = temporary?.parent
            drafts.toList().forEach(::removeBranch)
            if (resume != null) go(resume)
        }
        drafts.clear()
        remember()
    }

    private fun removeBranch(branch: StudyNode) {
        val parent = requireNotNull(branch.parent)
        val removed = branch.flow().toSet()
        parent.children.remove(branch)
        drafts.removeAll(removed)
        chosen.keys.removeAll(removed)
        if (chosen[parent] === branch) chosen.remove(parent)
    }

    fun discardAiPlay(origin: StudyNode) {
        val branch = node.ancestors().zipWithNext().firstOrNull { it.first === origin }?.second ?: return
        removeBranch(branch)
        go(origin)
    }

    private fun lastAiGameMove(human: Int, origin: StudyNode?) = generateSequence(node) { it.parent }
        .takeWhile { origin != null && it !== origin }.firstOrNull { game.move(it)?.color == human }

    fun canUndoAiPlay(human: Int, origin: StudyNode? = temporary?.parent) = lastAiGameMove(human, origin) != null

    fun undoAiPlay(human: Int, origin: StudyNode? = temporary?.parent) {
        val undone = lastAiGameMove(human, origin) ?: return
        val parent = requireNotNull(undone.parent)
        removeBranch(undone)
        go(parent)
    }

    fun timeline(): List<StudyNode> {
        val path = node.ancestors()
        val line = if (mode == ReviewMode.GUESS && !hint) path.asSequence()
            else path.asSequence() + generateSequence(next) { chosen[it]?.takeIf(it.children::contains) ?: it.children.firstOrNull() }
        val moves = mutableListOf<StudyNode>()
        var number = if (game.move(game.root) == null) 0 else -1
        for (step in line) {
            if (game.move(step) != null) number++
            if (moves.size <= number) moves.add(step) else moves[number] = step
        }
        return moves
    }

    fun note(value: String, at: StudyNode = node) = annotate(at, NOTE, value)
    fun favorite() = annotate(node, STUDY_FAVORITE, if (node[STUDY_FAVORITE] == "1") "" else "1")

    private fun annotate(at: StudyNode, property: String, value: String) {
        val old = at.properties[property]
        try {
            if (value.isBlank()) at.properties.remove(property) else at[property] = value
            if (!isDraft(at)) persistTree()
        } catch (error: Exception) {
            if (old == null) at.properties.remove(property) else at.properties[property] = old
            throw error
        }
    }

    fun confirmColors() {
        check(occupancy && sync.ready(SystemClock.elapsedRealtime())) { "Wait for matching occupancy before confirming colors" }
        colorConfirmed = true
        colorChecks.clear()
    }

    fun sensors(board: IntArray?, now: Long, allow: (Int) -> Unit) {
        if (!physical) return
        if (board == null) {
            resetSensors()
            physicalMessage = "Waiting for fresh board sensors"
            return
        }
        val actual = if (occupancy) IntArray(361) { if (board[it] == 0) 0 else 1 } else board
        sync.observe(actual, now)
        if (!sync.stable(now)) return
        if (sync.ready(now)) {
            if (occupancy && !colorConfirmed) {
                physicalMessage = "Occupancy matches. Verify stone colors on the screen and tap Confirm colors."
                correctionText = colorChecks.map { full -> "${fullCoordinate(full)} · ${colorName(target[full])}" }.joinToString("\n")
                return
            }
            synchronized = true
            physicalMessage = "Board synchronized"
            correctionText = ""
            return
        }
        if (synchronized && !inputLocked) {
            val candidate = sync.proposal(if (occupancy) 1 else position.next, game.size, now, allowRemoved = true)
            if (candidate != null) {
                val after = runCatching { game.legal(position, GoMove(position.next, candidate)) }.getOrNull()
                if (after != null && position.board.indices.all { p ->
                    val full = BoardPosition.fullPoint(p, game.size)
                    !different(board[full], target[full]) || p == candidate || target[full] != 0 && board[full] == 0 && after[p] == 0
                }) {
                    synchronized = false
                    sync.submitted()
                    allow(candidate)
                    return
                }
            }
        }
        synchronized = false
        colorConfirmed = false
        if (occupancy) colorChecks.addAll(target.indices.filter { target[it] != 0 && board[it] == 0 })
        physicalMessage = "Correct the board to match this position"
        correctionText = target.indices.filter { different(board[it], target[it]) }.joinToString("\n") { full ->
            val coordinate = fullCoordinate(full)
            when {
                target[full] == 0 -> "Remove stone at $coordinate"
                board[full] == 0 -> "Restore ${colorName(target[full])} at $coordinate"
                else -> "Replace stone at $coordinate with ${colorName(target[full])}"
            }
        }
    }

    fun lights(hardware: BoardHardware) {
        if (!physical || !hardware.active) { hardware.display(emptyMap(), 19); return }
        val board = hardware.observed ?: run { hardware.display(emptyMap(), game.size); return }
        val difference = target.indices.firstOrNull { different(board[it], target[it]) }
        val checks = if (occupancy && !colorConfirmed) colorChecks.firstOrNull { board[it] != 0 } else null
        val suggestion = guidedMove
        val guide = IntArray(361)
        if (physicalReady && !inputLocked && !playingAgainstAi) {
            if (optionOverlayActive && pickedCandidate == null) {
                optionLights.drop(ledPage * REVIEW_OPTION_LEDS).take(REVIEW_OPTION_LEDS).forEach {
                    guide[BoardPosition.fullPoint(it.point, game.size)] = it.rgb
                }
            } else suggestion?.point?.let {
                guide[BoardPosition.fullPoint(it, game.size)] = stoneLedRgb(suggestion.color)
            }
        }
        val point = difference ?: checks
        hardware.display(emptyMap(), game.size, guide, point?.let {
            it to if (target[it] == 0) 0x080000 else stoneLedRgb(target[it])
        })
    }

    private fun different(actual: Int, expected: Int) = if (occupancy) (actual == 0) != (expected == 0) else actual != expected
    private fun colorName(color: Int) = if (color == 1) "black" else "white"
    private fun fullCoordinate(point: Int): String {
        val local = (0 until game.size * game.size).firstOrNull { BoardPosition.fullPoint(it, game.size) == point }
        return if (local != null) game.coordinate(local) else "${"ABCDEFGHJKLMNOPQRST"[point % 19]}${point / 19 + 1} (outside the active grid)"
    }
}
