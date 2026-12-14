package cn.izis.izisbridge

import android.os.SystemClock
import org.json.JSONArray

internal enum class ReviewMode(val label: Int) { BROWSE(R.string.browse), GUIDED(R.string.guided), GUESS(R.string.guess) }
internal const val REVIEW_OPTION_LEDS = 12

internal class StudyReview(val entry: LibraryGame, private val library: StudyLibrary, private val preview: Boolean = false) {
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
    var reference: Int? = null
    var ledPage = 0
    var playingAgainstAi = false
    var josekiFailed = false
    var feedback = ""
        set(value) { field = value; josekiFailed = false }
    var awaitingColors = false
        private set
    private val drafts = linkedSetOf<StudyNode>()
    val hasDrafts get() = drafts.isNotEmpty()
    val temporary get() = node.ancestors().firstOrNull(drafts::contains)
    val insideTemporary get() = temporary != null
    fun isDraft(node: StudyNode) = node.ancestors().any(drafts::contains)
    fun savedSgf() = game.root.sgf(drafts)
    fun persistTree() = library.saveTree(entry, game.root, drafts)
    val insidePersonalLine get() = insideTemporary || node.ancestors().any { it[PERSONAL].isNotEmpty() }
    val isJoseki get() = entry.source == LibrarySource.JOSEKIPEDIA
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
            preview || mode == ReviewMode.GUESS && !hint -> null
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
        private set(value) { field = value; awaitingColors = false }
    var correctionText = ""
        private set
    var pendingMove: PhysicalMove? = null
        private set
    val observed get() = sync.observed
    var inputLocked = false

    init { syncTarget() }

    fun routing(value: Boolean, occupancyOnly: Boolean = occupancy) {
        require(!value || supportedSize) { library.localized.getString(R.string.physical_review_supports_and) }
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
        pendingMove = null
        correctionText = ""
    }

    fun go(destination: StudyNode) {
        if (destination === node) return
        val nextPosition = game.position(destination)
        destination.ancestors().zipWithNext().forEach { (a, b) -> chosen[a] = b }
        node = destination
        position = nextPosition
        hint = false
        reference = null
        pickedCandidate = null
        optionLights = emptyList()
        optionOverlayActive = false
        ledPage = 0
        feedback = ""
        syncTarget()
        remember()
    }

    fun remember() {
        if (!preview && !insideTemporary && savedPath(entry) != node.path()) {
            library.saveCursor(entry, node.path(), node)
        }
    }

    fun sequence(pv: org.json.JSONArray): List<StudyNode> {
        require(preview && pv.length() in 1..500) { library.localized.getString(R.string.invalid_sequence_length) }
        val line = mutableListOf(node)
        for (i in 0 until pv.length()) {
            play(game.coordinate(pv.getString(i)), true)
            line.add(node)
        }
        return line
    }

    fun play(point: Int?, forceVariation: Boolean = false) {
        val move = GoMove(position.next, point)
        game.legal(position, move)
        val existing = if (forceVariation) null else children.firstOrNull { game.move(it) == move }
        if (existing != null) {
            val original = existing === children.firstOrNull() && existing[PERSONAL].isEmpty()
            go(existing)
            feedback = when {
                existing[JOSEKI].isNotEmpty() -> library.localized.getString(R.string.josekipedia_continuation) + (josekiClass(existing)?.let { " · ${library.localized.getString(it)}" } ?: "")
                original -> library.localized.getString(R.string.matches_the_original_move)
                else -> library.localized.getString(R.string.matches_an_existing_variation)
            }
        } else {
            val child = game.add(node, move)
            if (!insideTemporary) drafts.add(child)
            go(child)
            feedback = library.localized.getString(R.string.personal_variation)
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
        check(occupancy && sync.ready(SystemClock.elapsedRealtime())) { library.localized.getString(R.string.wait_for_matching_occupancy_before_confirming_colors) }
        colorConfirmed = true
        colorChecks.clear()
    }

    fun sensors(board: IntArray?, now: Long, allow: (Int) -> Unit) {
        if (!physical) return
        if (board == null) {
            resetSensors()
            physicalMessage = library.localized.getString(R.string.waiting_for_fresh_board_sensors)
            return
        }
        val actual = if (occupancy) IntArray(361) { if (board[it] == 0) 0 else 1 } else board
        sync.observe(actual, now)
        val color = if (occupancy) 1 else position.next
        val candidate = if (synchronized && !inputLocked && mode != ReviewMode.BROWSE)
            sync.provisionalPoint(color, game.size) else null
        val move = candidate?.let { point ->
            sync.preview(point, color, game.size) { game.legal(position, GoMove(position.next, point)) }
        }
        pendingMove = move
        if (move != null && sync.matchesMove(color, game.size, move.point, move.prisoners)) {
            physicalMessage = library.localized.getString(R.string.checking_your_move)
            correctionText = ""
            if (sync.stable(now)) {
                synchronized = false
                sync.submitted()
                allow(move.point)
            }
            return
        }
        if (move == null && !sync.stable(now)) return
        if (!sync.stable(now)) return
        if (sync.ready(now)) {
            if (occupancy && !colorConfirmed) {
                physicalMessage = library.localized.getString(R.string.occupancy_matches_verify_stone_colors_on_the)
                awaitingColors = true
                correctionText = colorChecks.map { full -> "${fullCoordinate(full)} · ${colorName(target[full])}" }.joinToString("\n")
                return
            }
            synchronized = true
            physicalMessage = library.localized.getString(R.string.board_synchronized)
            correctionText = ""
            return
        }
        if (move == null) {
            synchronized = false
            colorConfirmed = false
            if (occupancy) colorChecks.addAll(target.indices.filter { target[it] != 0 && board[it] == 0 })
        }
        val prisoners = move?.prisoners.orEmpty().map { BoardPosition.fullPoint(it, game.size) }.toSet()
        val placed = move?.let { BoardPosition.fullPoint(it.point, game.size) }
        physicalMessage = library.localized.getString(R.string.correct_the_board_to_match_this_position)
        correctionText = target.indices.filter {
            it != placed && !(it in prisoners && board[it] == 0) && different(board[it], target[it])
        }.joinToString("\n") { full ->
            val coordinate = fullCoordinate(full)
            when {
                target[full] == 0 -> library.localized.getString(R.string.remove_stone_at, coordinate)
                board[full] == 0 -> library.localized.getString(R.string.restore_at, colorName(target[full]), coordinate)
                else -> library.localized.getString(R.string.replace_stone_at_with, coordinate, colorName(target[full]))
            }
        }
    }

    fun lights(hardware: BoardHardware) {
        if (!physical || !hardware.active) { hardware.display(emptyMap(), 19, review = true); return }
        val board = hardware.observed ?: run { hardware.display(emptyMap(), game.size, review = true); return }
        val difference = target.indices.firstOrNull { different(board[it], target[it]) }
        val suggestion = guidedMove
        val guide = IntArray(361)
        if (difference == null && (!occupancy || physicalReady) && !inputLocked && !playingAgainstAi) {
            val point = reference
            if (point != null && physicalReady && position.board[point] == 0) {
                guide[BoardPosition.fullPoint(point, game.size)] = 0x080808
            } else if (optionOverlayActive && pickedCandidate == null) {
                optionLights.drop(ledPage * REVIEW_OPTION_LEDS).take(REVIEW_OPTION_LEDS).forEach {
                    guide[BoardPosition.fullPoint(it.point, game.size)] = it.rgb
                }
            } else suggestion?.takeUnless { isJoseki && pickedCandidate == null }?.point?.let {
                guide[BoardPosition.fullPoint(it, game.size)] = stoneLedRgb(suggestion.color)
            }
        }
        val missing = missingStone(board)
        hardware.display(emptyMap(), game.size, guide, missing?.let { it to stoneLedRgb(target[it]) },
            turn = position.next, review = true)
    }

    internal fun missingStone(board: IntArray): Int? {
        val prisoners = pendingMove?.prisoners.orEmpty().map { BoardPosition.fullPoint(it, game.size) }.toSet()
        return target.indices.firstOrNull { target[it] != 0 && board[it] == 0 && it !in prisoners }
    }

    private fun different(actual: Int, expected: Int) = if (occupancy) (actual == 0) != (expected == 0) else actual != expected
    private fun colorName(color: Int) = library.localized.getString(if (color == 1) R.string.black_stone else R.string.white_stone)
    private fun fullCoordinate(point: Int): String {
        val local = (0 until game.size * game.size).firstOrNull { BoardPosition.fullPoint(it, game.size) == point }
        return if (local != null) game.coordinate(local) else library.localized.getString(R.string.outside_the_active_grid, "ABCDEFGHJKLMNOPQRST"[point % 19], point / 19 + 1)
    }
}
