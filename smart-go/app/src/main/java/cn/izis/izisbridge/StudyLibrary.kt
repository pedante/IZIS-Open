package cn.izis.izisbridge

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class LibrarySource(val label: String) {
    IZIS("IZIS Board"), SGF("SGF import"), OGS("OGS"), FOX("Fox Weiqi"), HISTORICAL("Historical"),
    CWI("CWI"), ELF("ELF OpenGo"), KIFUBARA("Kifubara"), GOGOD("GoGoD"), JOSEKIPEDIA("Josekipedia");

    val historical get() = this in listOf(HISTORICAL, CWI, ELF, KIFUBARA, GOGOD)
}

internal val newestLibraryGamesFirst = compareByDescending<LibraryGame> { it.date }
    .thenByDescending { it.legacy?.optLong("saved_at") ?: 0L }

internal data class LibraryGame(
    val id: String,
    val source: LibrarySource,
    val metadata: JSONObject,
    val game: StudyGame?,
    val legacy: JSONObject? = null,
    val overlay: JSONObject = JSONObject(),
    private val indexedOffline: Boolean = false,
) {
    val indexed get() = id.startsWith("hist-") || id.startsWith("cwi-")
    val offline get() = indexedOffline || overlay.has("sgf") || (!indexed && source != LibrarySource.OGS && game != null)
    val identity get() = metadata.optString("identity").ifBlank {
        if (source.historical) game?.let { runCatching { historicalIdentity(it) }.getOrNull() }.orEmpty() else ""
    }
    val sourceLabel get() = if (source == LibrarySource.HISTORICAL && game?.elf == true) "ELF OpenGo" else source.label
    fun meta(key: String) = game?.root?.get(key)?.takeIf { it.isNotBlank() } ?: metadata.optString(key)
    val title get() = overlay.optString("title").ifBlank {
        meta("GN").ifBlank { listOf(meta("PB"), meta("PW")).filter { it.isNotBlank() }.joinToString(" vs ").ifBlank { "Go game" } }
    }
    val size get() = game?.size ?: metadata.optInt("size")
    val date get() = meta("DT").ifBlank {
        val saved = legacy?.optLong("saved_at") ?: 0
        if (saved > 0) SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(saved)) else ""
    }
    val userColor get() = legacy?.let { record ->
        when (record.optInt("human")) {
            1 -> "B"
            2 -> "W"
            else -> listOf("B", "W").singleOrNull {
                record.optJSONObject("players")?.optJSONObject(it)?.optString("player_type") == "player:human"
            }
        }
    }
    private val played by lazy {
        val path = legacy?.optJSONArray("path")
        when {
            game == null -> null
            source == LibrarySource.JOSEKIPEDIA -> game.node(savedPath(this)).ancestors()
            path != null && legacy.isNull("result") && meta("RE").isBlank() ->
                game.node(List(path.length()) { path.getInt(it) }).ancestors()
            game.root[PERSONAL].isNotEmpty() -> game.main().toList()
            else -> game.main().takeWhile { it[PERSONAL].isEmpty() }.toList()
        }
    }
    fun recordedBoard() = requireNotNull(game).recordedBoard(requireNotNull(played))

    val moveCount by lazy {
        played?.count { "B" in it.properties || "W" in it.properties } ?: metadata.optInt("moveCount", -1)
    }
    val resumable get() = legacy != null && game != null && legacy.isNull("result") && meta("RE").isBlank() &&
        (moveCount > 0 || meta("HA").toIntOrNull()?.let { it > 1 } == true) &&
        (legacy.has("moves") || legacy.has("path") && legacy.has("players"))
    val abandoned get() = legacy != null && legacy.isNull("result") && moveCount == 0 &&
        game != null && game.root.children.isEmpty() && !favorite && overlay.optString("title").isBlank() &&
        !overlay.has("sgf") && meta("HA").toIntOrNull().let { it == null || it == 0 } &&
        meta("C").trim() in listOf("", "Japanese scoring.", "Chinese scoring.") &&
        game.root.properties.keys.all { it in setOf("GM", "FF", "CA", "AP", "SZ", "KM", "RU", "HA", "PB", "PW", "DT", "C", "PL", "BR", "WR") }
    fun outcome(context: Context) = if (resumable) context.getString(R.string.unfinished) else
        readableResult(meta("RE").ifBlank { legacy?.takeUnless { it.isNull("result") }?.optString("result").orEmpty() }, userColor, context::getString)
    fun matchDetails(context: Context) = if (!resumable) "" else {
        val next = game!!.position(played!!.last()).next
        val opponent = legacy?.optJSONObject("smartgo")
        listOfNotNull(opponent?.let { if (it.optString("program") == "katrain") it.opponentName(context) else "KataGo" },
            userColor?.let { context.getString(if (it == "B") R.string.you_black else R.string.you_white) },
            context.getString(if (next == 1) R.string.next_black else R.string.next_white)).joinToString(" · ")
    }
    val favorite get() = overlay.optBoolean("favorite")
    val mine get() = overlay.optBoolean("mine", source in listOf(LibrarySource.IZIS, LibrarySource.OGS))
    val comments by lazy { game?.root?.flow()?.any {
        it["C"].isNotBlank() && !(game.elf && elfStats(it) != null) || it["GC"].isNotBlank() || it[NOTE].isNotBlank()
    } ?: metadata.optBoolean("comments") }
    val analysis by lazy { game?.let { study ->
        val main = study.main().takeWhile { it[PERSONAL].isEmpty() }.filter { it === study.root || study.move(it) != null }.toList()
        when {
            main.isNotEmpty() && main.all { hasRecordedAnalysis(study, it) } -> "Complete AI"
            study.root.flow().any { hasRecordedAnalysis(study, it) } -> "Partial AI"
            else -> ""
        }
    } ?: metadata.optString("analysis") }

    fun matches(query: String): Boolean = query.isBlank() ||
        (sequenceOf(title, date, sourceLabel, metadata.optString("participants"), metadata.optString("attribution")) +
            sequenceOf("PB", "PW", "EV", "GN", "SO", "AN", "GC", "PC", "RE").map(::meta) +
            (game?.root?.flow()?.flatMap { sequenceOf(it["C"], it["GC"], it["N"], it[NOTE]) } ?: emptySequence()))
            .any { it.contains(query.trim(), ignoreCase = true) }
}

internal class StudyLibrary(private val context: Context, private val old: GameStore) {
    val localized get() = androidx.core.content.ContextCompat.getContextForLanguage(context)
    val historical = HistoricalIndex(context)
    private val directory = File(context.filesDir, "study-library").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("study_sources", Context.MODE_PRIVATE)
    private val ogs = AtomicFile(File(directory, "ogs.json"))
    var ogsPlayer: String
        get() = prefs.getString("ogsPlayer", "").orEmpty()
        set(value) { check(prefs.edit().putString("ogsPlayer", value).commit()) }

    private fun file(id: String): AtomicFile {
        require(id.matches(Regex("(?:izis-(?:desktop|cloud)-[0-9a-f]{32}|(?:sgf|hist|cwi)-[0-9a-f]{64}|ogs-[0-9]+|josekipedia)")))
        return AtomicFile(File(directory, "$id.json"))
    }
    private fun cursorFile(id: String): AtomicFile {
        file(id)
        return AtomicFile(File(directory, "$id.cursor"))
    }

    private fun withCursor(id: String, overlay: JSONObject): JSONObject {
        val cursor = runCatching { read(cursorFile(id)) }.getOrNull()
        cursor?.optJSONArray("position")?.let { overlay.put("position", it) }
        if (cursor?.has("positionKey") == true) overlay.put("positionKey", cursor.getString("positionKey"))
        return overlay
    }

    fun saveCursor(entry: LibraryGame, path: List<Int>, node: StudyNode? = null) {
        val cursor = JSONArray(path)
        val key = node?.let(::reviewPositionKey)
        write(cursorFile(entry.id), JSONObject().put("position", cursor).put("positionKey", key))
        entry.overlay.put("position", cursor).put("positionKey", key)
    }

    @Synchronized private fun read(file: AtomicFile) = try { JSONObject(file.readFully().toString(Charsets.UTF_8)) }
        catch (_: java.io.FileNotFoundException) { JSONObject() }

    @Synchronized private fun write(file: AtomicFile, value: JSONObject) {
        val out = file.startWrite()
        try { out.write(value.toString().toByteArray(Charsets.UTF_8)); file.finishWrite(out) }
        catch (failure: Exception) { file.failWrite(out); throw failure }
    }

    private val parsed = object : LinkedHashMap<String, Pair<String, StudyGame?>>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, StudyGame?>>?) = size > 32
    }
    @Synchronized private fun parse(id: String, sgf: String): StudyGame? {
        if (sgf.isEmpty()) return null
        parsed[id]?.takeIf { it.first == sgf }?.let { return it.second }
        val game = runCatching { StudyGame(readSgf(sgf).single()) }.getOrNull()
        parsed[id] = sgf to game
        return game
    }

    fun all(signal: android.os.CancellationSignal? = null, onUnreadable: () -> Unit = {}): List<LibraryGame> {
        val local = old.all().mapNotNull { record ->
            signal?.throwIfCanceled()
            recordOrSkip(onUnreadable) {
                val id = "izis-${record.getString("profile")}-${record.getString("id")}"
                val properties = withCursor(id, overlay(id, onUnreadable))
                val base = record.optString("sgf")
                val edited = properties.optString("sgf")
                val game = if (base.isNotEmpty() && edited.isNotEmpty() && base != edited) {
                    val merged = reconcileGame(base, edited, savedPath(properties), properties.optString("positionKey"))
                    if (merged != null) {
                        properties.put("position", JSONArray(merged.second))
                        merged.first
                    } else {
                        onUnreadable()
                        parse(id, edited)
                    }
                } else parse(id, edited.ifEmpty { base })
                if (!properties.has("title")) properties.put("title", old.title(record))
                if (!properties.has("favorite")) properties.put("favorite", old.favorite(record))
                LibraryGame(id, LibrarySource.IZIS, record, game, record, properties).takeUnless { it.abandoned }
            }
        }
        val online = recordOrSkip(onUnreadable) { read(ogs) }?.optJSONArray("rows") ?: JSONArray()
        val remote = (0 until online.length()).mapNotNull { i ->
            signal?.throwIfCanceled()
            recordOrSkip(onUnreadable) {
                val row = online.getJSONObject(i)
                "ogs-${row.getLong("id")}" to row
            }
        }.toMap()
        val saved = directory.list().orEmpty().map { it.removeSuffix(".bak") }
            .filter { it.endsWith(".json") }.map { it.removeSuffix(".json") }
            .filter { it.startsWith("sgf-") || it.startsWith("ogs-") }.toSet()
        return local + (saved + remote.keys).mapNotNull { id ->
            signal?.throwIfCanceled()
            recordOrSkip(onUnreadable) {
                val overlay = withCursor(id, read(file(id)))
                val metadata = remote[id] ?: overlay.optJSONObject("metadata") ?: return@recordOrSkip null
                val game = parse(id, overlay.optString("sgf"))
                val source = if (id.startsWith("ogs-")) LibrarySource.OGS else LibrarySource.valueOf(overlay.getString("source"))
                LibraryGame(id, source, metadata, game, overlay = overlay)
            }
        }
    }

    private fun <T> recordOrSkip(onUnreadable: () -> Unit, record: () -> T): T? =
        try { record() } catch (_: Exception) { onUnreadable(); null }

    private fun overlay(id: String, onUnreadable: () -> Unit) =
        recordOrSkip(onUnreadable) { read(file(id)) } ?: JSONObject()

    fun import(bytes: ByteArray, source: LibrarySource, mine: Boolean, attribution: String = ""): Int {
        val trees = readSgf(bytes).map(::StudyGame)
        if (source.historical && source != LibrarySource.HISTORICAL) {
            for (tree in trees) tree.root.flow().forEach { tree.move(it) }
            return trees.count { historical.put(source, it, attribution) }
        }
        for (tree in trees) {
            val id = "sgf-${fingerprint(tree.root.sgf())}"
            val sgf = tree.root.sgf()
            val destination = file(id)
            val existing = read(destination)
            if (!existing.has("sgf")) write(destination, JSONObject().put("sgf", sgf).put("source", source.name)
                .put("mine", mine).put("metadata", JSONObject().put("SO", attribution)))
            else if (mine && !existing.optBoolean("mine")) write(destination, existing.put("mine", true))
        }
        return trees.size
    }

    fun indexed(filter: HistoricalFilter, offset: Int, onUnreadable: () -> Unit = {}) = historical.query(filter, offset).map {
        hydrated(it, onUnreadable)
    }

    private fun hydrated(record: LibraryGame, unreadable: () -> Unit): LibraryGame {
        val personal = overlay(record.id, unreadable)
        record.overlay.keys().forEach { if (!personal.has(it)) personal.put(it, record.overlay.get(it)) }
        if (record.offline && !record.metadata.has("moveCount")) {
            // Migrate only visible pre-0.9.2 rows, outside the ordered cursor.
            runCatching { historical.cacheMoveCount(record) }.onFailure { unreadable() }
        }
        return record.copy(overlay = withCursor(record.id, personal))
    }

    fun page(filter: HistoricalFilter, page: Int, local: List<LibraryGame>, includeIndex: Boolean,
             signal: android.os.CancellationSignal? = null, unreadable: () -> Unit): List<List<LibraryGame>> {
        val comparator = libraryOrder(filter.sort)
        val matching = local.filter { signal?.throwIfCanceled(); it.matches(filter.search) }
        val sorted = matching.sortedWith(comparator)
        fun merge(indexed: Iterator<LibraryGame>): List<String> {
            var index = 0
            var next = if (indexed.hasNext()) indexed.next() else null
            val groups = linkedSetOf<String>()
            val limit = (page + 1) * LIBRARY_PAGE + 1
            while (groups.size < limit && (index < sorted.size || next != null)) {
                val localRecord = sorted.getOrNull(index)
                val fromIndex = next
                val entry = if (fromIndex != null && (localRecord == null || comparator.compare(fromIndex, localRecord) <= 0)) {
                    next = if (indexed.hasNext()) indexed.next() else null
                    fromIndex
                } else sorted[index++]
                groups.add(entry.groupKey())
            }
            return groups.drop(page * LIBRARY_PAGE)
        }

        if (includeIndex && filter.search.isNotBlank())
            historical.backfillAnnotations({ read(file(it)).optString("sgf").takeIf(String::isNotEmpty) }, unreadable, signal)
        val keys = if (includeIndex) historical.ordered(filter, (page + 2) * LIBRARY_PAGE, signal, unreadable, ::merge) else merge(emptyList<LibraryGame>().iterator())
        val identities = keys.filterNot { '-' in it }.toSet()
        val ids = keys.toSet()
        val indexedVersions = if (includeIndex && identities.isNotEmpty())
            historical.query(filter, 0, -1, identities, signal, unreadable) else emptyList()
        val indexedSingles = if (includeIndex && keys.any { '-' in it })
            historical.byIds(filter, ids.filter { '-' in it }.toSet(), signal, unreadable) else emptyList()
        val groups = (matching.filter { it.groupKey() in ids } + (indexedVersions + indexedSingles).map { signal?.throwIfCanceled(); hydrated(it, unreadable) })
            .groupBy { it.groupKey() }
        return keys.mapNotNull { groups[it]?.sortedWith(comparator) }
    }

    private val previews = File(context.cacheDir, "library-boards")

    fun preview(entry: LibraryGame): IntArray? {
        if (!entry.offline) return null
        // Archive IDs include the source and SGF. Mutable records also need both saved documents.
        val path = if (entry.source == LibrarySource.JOSEKIPEDIA) savedPath(entry) else entry.legacy?.optJSONArray("path")
        val key = if (entry.id.matches(Regex("hist-[0-9a-f]{64}")) && !entry.overlay.has("sgf")) entry.id
            else fingerprint(JSONArray(listOf(entry.id, entry.legacy?.optString("sgf"),
                entry.legacy?.optString("result"), entry.overlay.optString("sgf"), path)).toString())
        val file = File(previews, key)
        val count = entry.size * entry.size
        if (entry.size in 2..25 && file.length() == count.toLong()) {
            val bytes = runCatching { file.readBytes() }.getOrNull()
            if (bytes != null && bytes.size == count && bytes.all { it.toInt() in 0..2 })
                return IntArray(count) { bytes[it].toInt() }
        }
        val loaded = if (entry.game != null) entry else materialized(entry) ?: return null
        val board = loaded.recordedBoard()
        runCatching {
            previews.mkdirs()
            val files = previews.listFiles().orEmpty()
            if (files.size >= 160) files.sortedBy { it.lastModified() }.take(files.size - 120).forEach { it.delete() }
            file.writeBytes(ByteArray(board.size) { board[it].toByte() })
        }
        return board
    }

    fun materialized(entry: LibraryGame): LibraryGame? {
        val sgf = entry.overlay.optString("sgf").ifEmpty { historical.content(entry.id) ?: return null }
        return entry.copy(game = requireNotNull(parse(entry.id, sgf)) { "The saved SGF could not be opened" })
    }

    fun learn(entry: LibraryGame, game: StudyGame): LibraryGame {
        val info = historicalMetadata(game, entry.metadata)
        historical.update(entry, entry.overlay, info)
        return entry.copy(metadata = info, game = game)
    }

    fun online(rows: JSONArray, player: String) { write(ogs, JSONObject().put("player", player).put("rows", rows)) }
    fun onlineRows(player: String): JSONArray {
        val index = read(ogs)
        return if (index.optString("player") == player) index.optJSONArray("rows") ?: JSONArray() else JSONArray()
    }

    fun study(): LibraryGame {
        val overlay = withCursor("josekipedia", read(file("josekipedia")))
        val root = parse("josekipedia", overlay.optString("sgf")) ?: StudyGame(StudyNode().apply {
            this["GM"] = "1"; this["FF"] = "4"; this["SZ"] = "19"; this["GN"] = "Josekipedia"
            this["SO"] = "https://www.josekipedia.com/"; this[JOSEKI] = "1"
        })
        return LibraryGame("josekipedia", LibrarySource.JOSEKIPEDIA, JSONObject(), root, overlay = overlay)
    }

    fun update(entry: LibraryGame, key: String, value: Any) {
        if (key == "position" && value is JSONArray) {
            saveCursor(entry, (0 until value.length()).map(value::getInt))
            return
        }
        val data = read(file(entry.id))
        val hadDocument = data.has("sgf")
        data.put(key, value)
        if (entry.id.startsWith("cwi-") && key in listOf("favorite", "title", "mine", "keep", "sgf")) {
            if (key in listOf("title", "mine", "sgf")) data.put("personal", true)
            if (data.optBoolean("personal") || data.optBoolean("favorite") || data.optBoolean("keep")) {
                if (!data.has("sgf") && historical.content(entry.id) == null)
                    data.put("sgf", requireNotNull(entry.game) { "Open the game first" }.root.sgf())
            } else data.remove("sgf")
        }
        val info = if (entry.indexed && key == "sgf") {
            historicalMetadata(requireNotNull(parse(entry.id, value as String)), entry.metadata)
        } else entry.metadata
        data.put("metadata", info)
        if (entry.source == LibrarySource.OGS && key in listOf("favorite", "title", "mine")) {
            data.put("sgf", requireNotNull(entry.game) { "Open the OGS game first to keep an offline copy" }.root.sgf())
        }
        write(file(entry.id), data)
        entry.overlay.put(key, value)
        if (data.has("sgf")) entry.overlay.put("sgf", data.getString("sgf")) else entry.overlay.remove("sgf")
        if (entry.indexed) historical.update(entry, data, info, hadDocument != data.has("sgf") || key == "sgf")
        if (entry.legacy != null) when (key) {
            "title" -> old.rename(entry.legacy, value as String)
            "favorite" -> old.favorite(entry.legacy, value as Boolean)
        }
    }

    fun saveTree(entry: LibraryGame, root: StudyNode, exclude: StudyNode?) {
        update(entry, "sgf", root.sgf(exclude))
    }

    fun saveTree(entry: LibraryGame, root: StudyNode, excluded: Set<StudyNode>) {
        update(entry, "sgf", root.sgf(excluded))
    }
}

private fun LibraryGame.groupKey() = identity.ifBlank { id }

private fun libraryOrder(sort: String): Comparator<LibraryGame> {
    fun asciiLower(text: String) = text.map { if (it in 'A'..'Z') it.lowercaseChar() else it }.joinToString("")
    val base = when (sort) {
        "Last played" -> compareByDescending<LibraryGame> { it.legacy?.optLong("saved_at") ?: 0L }
        "Oldest first" -> compareBy<LibraryGame> { it.date }
        "Title" -> compareBy { asciiLower(it.title) }
        "Source" -> compareBy<LibraryGame> { it.source.name }.thenByDescending { it.date }
        "Board size" -> compareBy { it.size }
        "Comments" -> compareByDescending { it.comments }
        "AI coverage" -> compareBy { listOf("Complete AI", "Partial AI", "").indexOf(it.analysis) }
        "Favorites" -> compareByDescending { it.favorite }
        else -> compareByDescending<LibraryGame> { it.date }.thenByDescending { it.legacy?.optLong("saved_at") ?: 0L }
    }
    return base.thenBy { it.id }
}

internal fun savedPath(entry: LibraryGame) = savedPath(entry.overlay)

private fun savedPath(overlay: JSONObject): List<Int> = overlay.optJSONArray("position")?.let { path ->
    (0 until path.length()).map { path.getInt(it) }
}.orEmpty()


private val reviewPositionProperties = listOf("B", "W", "AB", "AW", "AE", "PL")

private fun positionProperties(node: StudyNode) = reviewPositionProperties.map { node.values(it).sorted() }

private fun reviewPositionKey(node: StudyNode) = fingerprint(JSONArray(node.ancestors().map(::positionProperties)).toString())

internal fun reconcileGame(source: String, personal: String, cursor: List<Int>, cursorKey: String = ""): Pair<StudyGame, List<Int>>? {
    val current = StudyGame(readSgf(source).single())
    val previous = StudyGame(readSgf(personal).single())
    if (current.size != previous.size || current.komi != previous.komi || current.rules != previous.rules ||
        current.root["HA"] != previous.root["HA"] || positionProperties(current.root) != positionProperties(previous.root)) return null

    val sourceResult = current.root.properties["RE"]
    val saved = previous.node(cursor)
    var destination = current.root
    val pending = java.util.ArrayDeque<Triple<StudyNode, StudyNode, Boolean>>()
    pending.push(Triple(previous.root, current.root, false))
    while (pending.isNotEmpty()) {
        val (old, fresh, copy) = pending.pop()
        if (old === saved) destination = fresh
        for ((property, values) in old.properties) {
            when {
                copy -> fresh.properties[property] = values
                property == EVALUATION -> fresh.properties[property] =
                    (fresh.properties[property].orEmpty() + values).distinct()
                property == NOTE || property !in fresh.properties -> fresh.properties[property] = values
            }
        }
        val candidates = fresh.children.groupBy(::positionProperties)
        val oldCounts = old.children.groupingBy(::positionProperties).eachCount()
        for (child in old.children) {
            val signature = positionProperties(child)
            val same = candidates[signature]?.singleOrNull()?.takeIf {
                oldCounts[signature] == 1 && child[PERSONAL].isEmpty()
            }
            val target = same ?: fresh.add()
            if (same == null && !copy) target[PERSONAL] = "1"
            pending.push(Triple(child, target, same == null))
        }
    }
    if (sourceResult == null) current.root.properties.remove("RE")
    if (cursorKey.isNotEmpty()) {
        val samePath = current.node(cursor)
        if (reviewPositionKey(samePath) == cursorKey) return current to cursor
        val matches = current.root.flow().filter { node ->
            node.ancestors().size == cursor.size + 1 && reviewPositionKey(node) == cursorKey
        }.take(2).toList()
        if (matches.size == 1) return current to matches.single().path()
        if (reviewPositionKey(destination) != cursorKey) destination = current.root
    }
    return current to destination.path()
}

internal fun readableResult(value: String, human: String?, text: (Int) -> String): String {
    val result = value.trim().uppercase(Locale.ROOT)
    if (result in listOf("", "?")) return text(R.string.result_missing)
    if (result in listOf("0", "DRAW", "JIGO")) return text(R.string.draw)
    if (!result.startsWith("W+") && !result.startsWith("B+")) return value
    val winner = text(if (result.first() == 'B') R.string.black_detail else R.string.white_detail)
    val reason = when (val margin = result.drop(2)) {
        "R", "RESIGN" -> text(R.string.win_resign).format(winner)
        "T", "TIME" -> text(R.string.win_time).format(winner)
        "F", "FORFEIT" -> text(R.string.win_forfeit).format(winner)
        "" -> text(R.string.win_game).format(winner)
        else -> "$winner +$margin"
    }
    return reason + when (human) {
        null -> ""
        result.take(1) -> text(R.string.won)
        else -> text(R.string.lost)
    }
}
