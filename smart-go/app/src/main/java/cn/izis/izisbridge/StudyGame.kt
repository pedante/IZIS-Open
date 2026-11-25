package cn.izis.izisbridge

import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.Charset
import java.security.MessageDigest

internal data class SgfMark(val point: Int, val kind: String, val text: String = "", val end: Int? = null)

internal const val NOTE = "IZISNOTE"
internal const val EVALUATION = "IZISAI"
internal const val PERSONAL = "IZISVAR"
internal const val JOSEKI = "IZISJP"
internal const val STUDY_FAVORITE = "IZISFAV"

internal class StudyNode(val parent: StudyNode? = null) {
    // Preserve property values as written, including escaped separators in composed values.
    val properties = linkedMapOf<String, List<String>>()
    val children = mutableListOf<StudyNode>()
    fun values(key: String) = properties[key].orEmpty().map(::sgfText)
    operator fun get(key: String) = values(key).firstOrNull().orEmpty()
    operator fun set(key: String, value: String) { properties[key] = listOf(sgfEscape(value)) }
    fun append(key: String, value: String) { properties[key] = properties[key].orEmpty() + sgfEscape(value) }
    fun add() = StudyNode(this).also { children.add(it) }
    fun ancestors() = generateSequence(this) { it.parent }.toList().asReversed()
    fun path() = ancestors().drop(1).map { it.parent!!.children.indexOf(it) }
    fun flow(): Sequence<StudyNode> = sequence {
        val pending = java.util.ArrayDeque<StudyNode>()
        pending.push(this@StudyNode)
        while (pending.isNotEmpty()) {
            val node = pending.pop()
            yield(node)
            node.children.asReversed().forEach(pending::push)
        }
    }
}

private fun sgfEscape(value: String) = value.replace("\\", "\\\\").replace("]", "\\]")
private fun sgfText(value: String): String = buildString {
    var index = 0
    while (index < value.length) {
        val ch = value[index++]
        if (ch != '\\' || index == value.length) append(ch)
        else {
            val escaped = value[index++]
            if (escaped == '\r' && value.getOrNull(index) == '\n') index++
            if (escaped != '\r' && escaped != '\n') append(escaped)
        }
    }
}

internal fun readSgf(bytes: ByteArray): List<StudyNode> {
    // Preserve bytes through the lexical pass so CA is read at the root of each tree.
    val input = bytes.toString(Charsets.ISO_8859_1).removePrefix("\u00ef\u00bb\u00bf")
    return readSgf(input).onEach { root ->
        val declared = root["CA"]
        val charset = if (declared.isNotEmpty()) Charset.forName(declared) else {
            // Keep compatibility with unlabelled UTF-8 files and the FF[4] Latin-1 default.
            if (root.flow().all { node ->
                node.properties.values.flatten().all { value ->
                    runCatching { decodeSgfValue(value, Charsets.UTF_8) }.isSuccess
                }
            }) Charsets.UTF_8 else Charsets.ISO_8859_1
        }
        if (charset != Charsets.ISO_8859_1) {
            root.flow().forEach { node ->
                node.properties.replaceAll { _, values -> values.map { decodeSgfValue(it, charset) } }
            }
        }
    }
}

private fun decodeSgfValue(value: String, charset: Charset): String =
    try {
        charset.newDecoder().decode(java.nio.ByteBuffer.wrap(value.toByteArray(Charsets.ISO_8859_1))).toString()
    } catch (e: java.nio.charset.CharacterCodingException) {
        throw IllegalArgumentException("SGF text does not match ${charset.name()}", e)
    }

// FF[4] collection syntax with a stack for branch boundaries. No property is flattened.
internal fun readSgf(text: String): List<StudyNode> {
    val roots = mutableListOf<StudyNode>()
    val branches = mutableListOf<StudyNode?>()
    var node: StudyNode? = null
    var index = 0
    var token = ' '
    fun skip() { while (text.getOrNull(index)?.isWhitespace() == true) index++ }
    while (index < text.length) {
        skip()
        val next = text.getOrNull(index++) ?: break
        when (next) {
            '(' -> {
                require(branches.isEmpty() || token in ";)") { "SGF variation has no parent" }
                branches.add(node)
            }
            ')' -> {
                require(branches.isNotEmpty() && token in ";)") { "Empty or unbalanced SGF tree" }
                node = branches.removeAt(branches.lastIndex)
            }
            ';' -> {
                require(branches.isNotEmpty() && token != ')') { "Invalid SGF node" }
                val current = node?.add() ?: StudyNode().also(roots::add)
                while (true) {
                    skip()
                    val start = index
                    while (text.getOrNull(index) in 'A'..'Z') index++
                    if (index == start) break
                    val key = text.substring(start, index)
                    val values = mutableListOf<String>()
                    skip()
                    while (text.getOrNull(index) == '[') {
                        val valueStart = ++index
                        while (index < text.length && text[index] != ']') {
                            if (text[index++] == '\\') index++
                        }
                        require(text.getOrNull(index) == ']') { "Unclosed SGF property $key" }
                        values.add(text.substring(valueStart, index++))
                        skip()
                    }
                    require(values.isNotEmpty()) { "Missing SGF value for $key" }
                    current.properties[key] = current.properties[key].orEmpty() + values
                }
                node = current
            }
            else -> throw IllegalArgumentException("Unexpected SGF token at character $index")
        }
        token = next
    }
    require(branches.isEmpty() && roots.isNotEmpty()) { "Incomplete SGF collection" }
    return roots
}

internal fun StudyNode.sgf(exclude: StudyNode? = null): String = sgf(setOfNotNull(exclude))

internal fun StudyNode.sgf(excluded: Set<StudyNode>): String = buildString {
    val pending = java.util.ArrayDeque<Any>()
    pending.push(this@sgf)
    pending.push("(")
    while (pending.isNotEmpty()) when (val item = pending.pop()) {
        is String -> append(item)
        is StudyNode -> {
            append(';')
            if (item.parent == null) append("CA[UTF-8]")
            item.properties.forEach { (key, values) ->
                if (key != "CA" || item.parent != null) {
                    append(key)
                    values.forEach { append('[').append(it).append(']') }
                }
            }
            val kids = item.children.filterNot(excluded::contains)
            if (kids.size == 1) pending.push(kids.single())
            else kids.asReversed().forEach { child -> pending.push(")"); pending.push(child); pending.push("(") }
        }
    }
    append(')')
}

internal fun fingerprint(text: String) =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

internal class StudyGame(val root: StudyNode) {
    val size = root["SZ"].ifEmpty { "19" }.let { dimensions ->
        val sizes = dimensions.split(':')
        require(sizes.size <= 2 && sizes.all { it == sizes[0] }) { "Review currently supports square boards" }
        sizes[0].toIntOrNull()?.takeIf { it in 2..25 } ?: error("Unsupported board size")
    }
    val rules = root["RU"]
    val komi = root["KM"].toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
    val elf = root["AP"].contains("elf", true) || root["AN"].contains("elf", true) ||
        root["SO"].contains("elfopengo", true) ||
        main().drop(1).take(8).count { elfStats(it) != null } >= 3
    init { require(root["GM"].ifEmpty { "1" } == "1") { "Only Go SGF records can be reviewed" } }

    fun node(path: List<Int>) = path.fold(root) { parent, index -> parent.children.getOrNull(index) ?: return root }
    fun main(from: StudyNode = root) = generateSequence(from) { it.children.firstOrNull() }
    fun point(sgf: String): Int? {
        if (sgf.isEmpty() || sgf == "tt" && size <= 19) return null
        require(sgf.length == 2 && sgf[0] - 'a' in 0 until size && sgf[1] - 'a' in 0 until size) { "Invalid SGF point $sgf" }
        return (size - 1 - (sgf[1] - 'a')) * size + (sgf[0] - 'a')
    }
    fun coordinate(p: Int?) = p?.let { "${"ABCDEFGHJKLMNOPQRSTUVWXYZ"[it % size]}${it / size + 1}" } ?: "pass"
    fun coordinate(move: String): Int? {
        if (move.equals("pass", true)) return null
        val x = "ABCDEFGHJKLMNOPQRSTUVWXYZ".indexOf(move.firstOrNull()?.uppercaseChar() ?: ' ')
        val y = (move.drop(1).toIntOrNull() ?: 0) - 1
        require(x in 0 until size && y in 0 until size) { "Invalid engine coordinate" }
        return y * size + x
    }
    fun move(node: StudyNode): GoMove? = when {
        "B" in node.properties -> GoMove(1, point(node["B"]))
        "W" in node.properties -> GoMove(2, point(node["W"]))
        else -> null
    }
    fun add(parent: StudyNode, move: GoMove) = parent.add().apply {
        this[if (move.color == 1) "B" else "W"] = move.point?.let { "${'a' + it % size}${'a' + size - 1 - it / size}" }.orEmpty()
        this[PERSONAL] = "1"
    }
    fun markup(node: StudyNode): List<SgfMark> = buildList {
        fun intersection(value: String) = runCatching { point(value) }.getOrNull()
        for (kind in listOf("CR", "MA", "SQ", "TR", "SL", "DD", "LB", "LN", "AR", "TB", "TW")) {
            for (value in node.values(kind)) {
                val from = intersection(value.substringBefore(':')) ?: continue
                val tail = value.substringAfter(':', "")
                when (kind) {
                    "LB" -> if (tail.isNotBlank()) add(SgfMark(from, kind, text = tail))
                    "LN", "AR" -> intersection(tail)?.let { add(SgfMark(from, kind, end = it)) }
                    else -> {
                        val to = intersection(tail) ?: from
                        for (y in minOf(from / this@StudyGame.size, to / this@StudyGame.size)..maxOf(from / this@StudyGame.size, to / this@StudyGame.size))
                            for (x in minOf(from % this@StudyGame.size, to % this@StudyGame.size)..maxOf(from % this@StudyGame.size, to % this@StudyGame.size))
                                add(SgfMark(y * this@StudyGame.size + x, kind))
                    }
                }
            }
        }
    }

    private fun setup(node: StudyNode, board: IntArray): Boolean {
        var edited = false
        for ((key, color) in listOf("AE" to 0, "AB" to 1, "AW" to 2)) for (value in node.values(key)) {
            val range = value.split(':')
            val first = point(range.first()) ?: error("Empty setup point")
            val last = point(range.last()) ?: error("Empty setup point")
            for (y in minOf(first / size, last / size)..maxOf(first / size, last / size))
                for (x in minOf(first % size, last % size)..maxOf(first % size, last % size)) board[y * size + x] = color
            edited = true
        }
        return edited
    }
    fun position(node: StudyNode): StudyPosition {
        var board = IntArray(size * size)
        val history = mutableListOf(board)
        var next = if (root["HA"].toIntOrNull()?.let { it >= 2 } == true) 2 else 1
        val sideHistory = mutableListOf(next)
        var count = 0
        var initial = board
        var initialPlayer = next
        val moves = mutableListOf<GoMove>()
        val captures = IntArray(3)
        for (step in node.ancestors()) {
            val setup = board.copyOf()
            val edited = setup(step, setup)
            if (step["PL"] in listOf("B", "W")) next = if (step["PL"] == "B") 1 else 2
            val move = move(step)
            if (edited || step["PL"].isNotEmpty() || move != null && move.color != next) {
                board = setup
                if (edited) {
                    history.clear()
                    sideHistory.clear()
                    history.add(board)
                    sideHistory.add(move?.color ?: next)
                } else if (step["PL"].isNotEmpty()) sideHistory[sideHistory.lastIndex] = next
                initial = board
                initialPlayer = move?.color ?: next
                moves.clear()
            }
            if (move != null) {
                val replaced = move.point?.let { board[it] != 0 } ?: false
                val after = recordedBoard(board, move)
                if (after !== board) {
                    for (point in board.indices) {
                        val color = board[point]
                        if (color != 0 && after[point] == 0) captures[3 - color]++
                    }
                }
                board = after
                history.add(board)
                next = 3 - move.color
                sideHistory.add(next)
                if (move.point != null && (replaced || after[move.point] != move.color)) {
                    // A normal engine query cannot replay a forced replacement or suicide under every ruleset.
                    initial = after
                    initialPlayer = next
                    moves.clear()
                } else moves.add(move)
                count++
            }
        }
        return StudyPosition(board, next, count, history, sideHistory, initial, initialPlayer, moves, captures)
    }

    private fun recordedBoard(board: IntArray, move: GoMove): IntArray {
        if (move.point == null) return board
        val base = if (board[move.point] != 0) board.copyOf().apply { this[move.point] = 0 } else board
        return boardAfterMove(size, base, move.point, move.color, allowSuicide = true)
    }
    fun legal(position: StudyPosition, move: GoMove): IntArray {
        require(move.color == position.next) { "It is " + if (position.next == 1) "Black’s turn" else "White’s turn" }
        val p = move.point ?: return position.board
        val rule = rules.lowercase()
        val newZealand = rule in listOf("new zealand", "new-zealand")
        val result = boardAfterMove(size, position.board, p, move.color, newZealand || rule == "tromp-taylor")
        val repeated = when {
            rule in listOf("cn", "chinese", "chinese-ogs", "tromp-taylor") -> position.history.any { it.contentEquals(result) }
            rule == "aga" || newZealand -> position.history.indices.any { i ->
                position.sideHistory[i] == 3 - move.color && position.history[i].contentEquals(result)
            }
            else -> position.history.getOrNull(position.history.lastIndex - 1)?.contentEquals(result) == true
        }
        require(!repeated) { "This move repeats a prohibited position" }
        return result
    }
    fun query(position: StudyPosition, visits: Int): JSONObject {
        val original = rules.lowercase()
        val engineRules = when (original) {
            "", "jp", "japanese" -> "japanese"
            "cn", "chinese" -> "chinese-ogs"
            "korean", "aga", "chinese-ogs", "tromp-taylor", "new zealand", "new-zealand" -> original.replace("new zealand", "new-zealand")
            else -> error("The selected engine cannot represent SGF rules $rules")
        }
        fun color(value: Int) = if (value == 1) "B" else "W"
        return JSONObject().put("boardXSize", size).put("boardYSize", size)
            .put("rules", engineRules).put("komi", komi).put("maxVisits", visits)
            .put("analyzeTurns", JSONArray(listOf(position.moves.size)))
            .put("includePolicy", true).put("includeOwnership", true)
            .put("overrideSettings", JSONObject().put("reportAnalysisWinratesAs", "BLACK"))
            .put("initialPlayer", color(position.initialPlayer))
            .put("initialStones", JSONArray(position.initial.asIterable().mapIndexedNotNull { p, c -> if (c == 0) null else listOf(color(c), coordinate(p)) }))
            .put("moves", JSONArray(position.moves.map { listOf(color(it.color), coordinate(it.point)) }))
    }
}

internal data class StudyPosition(val board: IntArray, val next: Int, val count: Int, val history: List<IntArray>, val sideHistory: List<Int>,
    val initial: IntArray, val initialPlayer: Int, val moves: List<GoMove>, val captures: IntArray)
