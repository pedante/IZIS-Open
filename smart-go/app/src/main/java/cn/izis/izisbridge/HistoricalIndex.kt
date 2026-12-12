package cn.izis.izisbridge

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject
import android.database.Cursor
import android.os.CancellationSignal
import java.io.File
import java.io.InputStream
import java.util.Locale

internal const val LIBRARY_PAGE = 40
internal data class HistoricalFilter(val search: String = "", val source: LibrarySource? = null, val collection: String? = null,
    val player: String = "", val event: String = "", val period: String = "", val size: Int? = null, val flag: String = "",
    val sort: String = "", val favorite: Boolean = false, val mine: Boolean = false)
internal data class ArchiveResult(val added: Int, val skipped: Int, val existing: Int)

internal fun folded(text: String) = text.trim().lowercase(Locale.ROOT)

internal fun historicalIdentity(game: StudyGame): String? {
    val moves = game.main().takeWhile { it[PERSONAL].isEmpty() }.mapNotNull(game::move).toList()
    if (moves.size < 12) return null
    return fingerprint(buildString {
        append(game.size).append('|')
        for (node in game.main().takeWhile { it[PERSONAL].isEmpty() }) {
            for (key in listOf("AB", "AW", "AE", "PL")) if (key in node.properties) append(key).append(node.values(key).sorted()).append(';')
            game.move(node)?.let { append(it.color).append(':').append(it.point).append(';') }
        }
    })
}

internal fun historicalMetadata(game: StudyGame, initial: JSONObject): JSONObject {
    val info = JSONObject(initial.toString())
    for (key in listOf("PB", "PW", "DT", "EV", "RE", "GN", "PC", "SO", "AN"))
        game.root[key].takeIf(String::isNotBlank)?.let { info.put(key, it) }
    val record = LibraryGame("", LibrarySource.HISTORICAL, info, game)
    return info.put("moveCount", record.moveCount).put("size", game.size).put("comments", record.comments).put("analysis", record.analysis)
        .put("identity", runCatching { historicalIdentity(game) }.getOrNull())
}

/** Metadata and read-only archive records. Personal changes stay in the existing Library overlay files. */
internal class HistoricalIndex(context: Context) : SQLiteOpenHelper(context, File(context.filesDir, "historical-index.db").absolutePath, null, 4) {
    @Volatile var upgrading = false
        private set

    init { setWriteAheadLoggingEnabled(true) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE games (id TEXT PRIMARY KEY, source TEXT NOT NULL, info TEXT NOT NULL,
            sgf TEXT, groupset TEXT NOT NULL DEFAULT '', offline INTEGER NOT NULL DEFAULT 0,
            favorite INTEGER NOT NULL DEFAULT 0, mine INTEGER NOT NULL DEFAULT 0, title TEXT NOT NULL, date TEXT NOT NULL,
            size INTEGER NOT NULL, players TEXT NOT NULL, event TEXT NOT NULL, search TEXT NOT NULL,
            comments INTEGER NOT NULL, analysis TEXT NOT NULL, identity TEXT NOT NULL, annotations TEXT)""")
        db.execSQL("CREATE INDEX games_date ON games(date, id)")
        db.execSQL("CREATE INDEX games_identity ON games(identity)")
        collectionIndexes(db)
    }

    private fun collectionIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX games_favorites_date ON games(date DESC, id) WHERE favorite = 1")
        db.execSQL("CREATE INDEX games_mine_date ON games(date DESC, id) WHERE mine = 1")
        db.execSQL("CREATE INDEX games_missing_annotations ON games(id) WHERE annotations IS NULL AND offline = 1")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        upgrading = true
        try {
            if (oldVersion < 2) db.execSQL("ALTER TABLE games ADD COLUMN mine INTEGER NOT NULL DEFAULT 0")
            if (oldVersion < 3) db.execSQL("ALTER TABLE games ADD COLUMN annotations TEXT")
            if (oldVersion < 4) collectionIndexes(db)
        } finally { upgrading = false }
    }

    private fun fields(source: LibrarySource, info: JSONObject, title: String = ""): ContentValues {
        fun meta(key: String) = info.optString(key)
        val players = listOf(meta("PB"), meta("PW"), meta("participants")).filter(String::isNotBlank)
        val name = title.ifBlank { meta("GN").ifBlank { players.take(2).joinToString(" vs ").ifBlank { "Go game" } } }
        return ContentValues().apply {
            put("source", source.name); put("info", info.toString()); put("title", name); put("date", meta("DT"))
            put("size", info.optInt("size")); put("players", folded(players.joinToString(" "))); put("event", folded(meta("EV")))
            put("search", folded((listOf(name, source.label, meta("DT"), meta("EV"), meta("RE"), meta("PC"), meta("attribution")) + players).joinToString(" ")))
            put("comments", info.optBoolean("comments")); put("analysis", meta("analysis")); put("identity", meta("identity"))
        }
    }

    fun index(collection: CwiCollection, rows: List<JSONObject>) {
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            for (row in rows) {
                val link = row.getString("SO")
                val id = "cwi-${fingerprint(link)}"
                val group = "|${collection.url}|"
                row.put("link", link).put("attribution", "Andries Brouwer / CWI · $link")
                val inserted = db.insertWithOnConflict("games", null, fields(LibrarySource.CWI, row).apply {
                    put("id", id); put("groupset", group)
                }, SQLiteDatabase.CONFLICT_IGNORE)
                if (inserted == -1L) db.execSQL("UPDATE games SET groupset = groupset || ? WHERE id = ? AND instr(groupset, ?) = 0",
                    arrayOf(group, id, group))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun put(source: LibrarySource, game: StudyGame, attribution: String): Boolean = put(writableDatabase, source, game, attribution)

    private fun put(db: SQLiteDatabase, source: LibrarySource, game: StudyGame, attribution: String): Boolean {
        val sgf = game.root.sgf()
        val id = "hist-${fingerprint(source.name + '\n' + sgf)}"
        val info = historicalMetadata(game, JSONObject().put("attribution", attribution))
        val values = fields(source, info).apply {
            put("id", id); put("sgf", sgf); put("offline", true); put("annotations", game.annotationText())
        }
        return db.insertWithOnConflict("games", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun importArchive(source: LibrarySource, input: InputStream, attribution: String,
                      cancelled: () -> Unit, progress: (Int) -> Unit): ArchiveResult {
        var added = 0
        var existing = 0
        var skipped = 0
        var checked = 0
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            readHistoricalArchive(input, cancelled) { bytes ->
                cancelled()
                val records = runCatching {
                    readSgf(bytes).map(::StudyGame).onEach { tree -> tree.root.flow().forEach { tree.move(it) } }
                }.getOrNull()
                if (records == null) skipped++ else for (tree in records) {
                    if (put(db, source, tree, attribution)) added++ else existing++
                }
                progress(++checked)
            }
            cancelled()
            require(added + existing > 0) { "No valid SGF games in this archive" }
            db.setTransactionSuccessful()
            return ArchiveResult(added, skipped, existing)
        } finally { db.endTransaction() }
    }

    fun content(id: String): String? {
        val db = readableDatabase
        val length = db.rawQuery("SELECT length(sgf) FROM games WHERE id = ?", arrayOf(id)).use {
            if (it.moveToFirst() && !it.isNull(0)) it.getInt(0) else return null
        }
        return buildString(length) {
            for (start in 1..length step 131_072) {
                db.rawQuery("SELECT substr(sgf, ?, 131072) FROM games WHERE id = ?", arrayOf(start.toString(), id)).use {
                    check(it.moveToFirst())
                    append(it.getString(0))
                }
            }
        }
    }

    fun update(entry: LibraryGame, overlay: JSONObject, metadata: JSONObject, reindex: Boolean = false) {
        val values = fields(entry.source, metadata, overlay.optString("title")).apply {
            put("favorite", overlay.optBoolean("favorite"))
            put("mine", overlay.optBoolean("mine"))
            put("offline", entry.id.startsWith("hist-") || overlay.has("sgf"))
        }
        val document = overlay.optString("sgf")
        if (reindex) {
            if (document.isNotEmpty()) values.put("annotations", StudyGame(readSgf(document).single()).annotationText())
            else values.putNull("annotations")
        }
        writableDatabase.update("games", values, "id = ?", arrayOf(entry.id))
    }

    fun cacheMoveCount(record: LibraryGame) {
        val sgf = content(record.id) ?: return
        val game = StudyGame(readSgf(sgf).single())
        val count = record.copy(game = game).moveCount
        val old = record.metadata.toString()
        record.metadata.put("moveCount", count)
        writableDatabase.execSQL("UPDATE games SET info = ? WHERE id = ? AND info = ?",
            arrayOf(record.metadata.toString(), record.id, old))
    }

    fun backfillAnnotations(overlay: (String) -> String?, unreadable: () -> Unit, signal: CancellationSignal?) {
        val db = writableDatabase
        // Backfill a bounded batch of IDs at a time. Large SGFs never enter this cursor.
        var after = ""
        while (true) {
            val ids = db.rawQuery("SELECT id FROM games WHERE annotations IS NULL AND offline = 1 AND id > ? ORDER BY id LIMIT 64",
                arrayOf(after), signal).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
            if (ids.isEmpty()) return
            for (id in ids) {
                signal?.throwIfCanceled()
                val annotations = try {
                    (overlay(id) ?: content(id))?.let { StudyGame(readSgf(it).single()).annotationText() }.orEmpty()
                } catch (_: Exception) {
                    unreadable()
                    continue
                }
                db.execSQL("UPDATE games SET annotations = ? WHERE id = ? AND annotations IS NULL", arrayOf(annotations, id))
            }
            after = ids.last()
        }
    }

    fun query(filter: HistoricalFilter, offset: Int, limit: Int = LIBRARY_PAGE + 1,
              identities: Set<String> = emptySet(), signal: CancellationSignal? = null, unreadable: () -> Unit = {}): List<LibraryGame> =
        select(filter, if (limit < 0) null else "$offset, $limit", identities, signal = signal).use { cursor ->
            buildList { while (cursor.moveToNext()) {
                signal?.throwIfCanceled()
                row(cursor, unreadable)?.let(::add)
            } }
        }

    fun byIds(filter: HistoricalFilter, ids: Set<String>, signal: CancellationSignal?, unreadable: () -> Unit): List<LibraryGame> =
        select(filter, null, emptySet(), ids, signal).use { cursor ->
            buildList { while (cursor.moveToNext()) {
                signal?.throwIfCanceled()
                row(cursor, unreadable)?.let(::add)
            } }
        }

    fun <T> ordered(filter: HistoricalFilter, initialLimit: Int, signal: CancellationSignal?, unreadable: () -> Unit,
                    collect: (Iterator<LibraryGame>) -> T): T {
        // API 25 SQLiteCursor counts the entire result on its first move. Bound the common case.
        var limit: String? = initialLimit.toString()
        while (true) {
            select(filter, limit, emptySet(), signal = signal).use { cursor ->
                val records = generateSequence {
                    while (cursor.moveToNext()) {
                        signal?.throwIfCanceled()
                        row(cursor, unreadable)?.let { return@generateSequence it }
                    }
                    null
                }
                val result = collect(records.iterator())
                if (limit == null || !cursor.isAfterLast || cursor.count < initialLimit) return result
            }
            // Dense duplicate groups or damaged rows may need more candidates to fill this page.
            limit = null
        }
    }

    private fun row(cursor: Cursor, unreadable: () -> Unit): LibraryGame? = try {
        val info = JSONObject(cursor.getString(2))
        val overlay = JSONObject().put("title", cursor.getString(4))
            .put("favorite", cursor.getInt(5) != 0).put("mine", cursor.getInt(6) != 0)
        LibraryGame(cursor.getString(0), LibrarySource.valueOf(cursor.getString(1)), info, null,
            overlay = overlay, indexedOffline = cursor.getInt(3) != 0)
    } catch (_: Exception) {
        unreadable()
        null
    }

    private fun select(filter: HistoricalFilter, limit: String?, identities: Set<String>, ids: Set<String> = emptySet(),
                       signal: CancellationSignal? = null): Cursor {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        fun condition(sql: String, value: String) { clauses.add(sql); args.add(value) }
        filter.source?.let { condition("source = ?", it.name) }
        filter.collection?.let { condition("instr(groupset, ?) > 0", "|$it|") }
        if (filter.search.isNotBlank()) {
            clauses.add("(instr(search, ?) > 0 OR instr(annotations, ?) > 0)")
            repeat(2) { args.add(folded(filter.search)) }
        }
        if (identities.isNotEmpty()) {
            clauses.add("identity IN (${identities.joinToString { "?" }})")
            args.addAll(identities)
        }
        if (ids.isNotEmpty()) {
            clauses.add("id IN (${ids.joinToString { "?" }})")
            args.addAll(ids)
        }
        if (filter.player.isNotBlank()) condition("instr(players, ?) > 0", folded(filter.player))
        if (filter.event.isNotBlank()) condition("instr(event, ?) > 0", folded(filter.event))
        if (filter.period.isNotBlank()) condition("instr(date, ?) = 1", filter.period)
        filter.size?.let { condition("size = ?", it.toString()) }
        if (filter.favorite || filter.flag == "Favorites") clauses.add("favorite = 1")
        if (filter.mine) clauses.add("mine = 1")
        when (filter.flag) {
            "With comments" -> clauses.add("comments = 1")
            "Any AI analysis" -> clauses.add("analysis <> ''")
            "Complete AI", "Partial AI" -> condition("analysis = ?", filter.flag)
            "Offline" -> clauses.add("offline = 1")
            "Online only" -> clauses.add("offline = 0")
        }
        val order = when (filter.sort) {
            "Oldest first" -> "date ASC"; "Title" -> "title COLLATE NOCASE"; "Source" -> "source, date DESC"
            "Board size" -> "size ASC"; "Comments" -> "comments DESC"; "AI coverage" -> "CASE analysis WHEN 'Complete AI' THEN 0 WHEN 'Partial AI' THEN 1 ELSE 2 END"
            "Favorites" -> "favorite DESC"; else -> "date DESC"
        }
        signal?.throwIfCanceled()
        val sql = buildString {
            append("SELECT id, source, info, offline, title, favorite, mine FROM games")
            if (clauses.isNotEmpty()) append(clauses.joinToString(" AND ", " WHERE "))
            append(" ORDER BY $order, id")
            if (limit != null) append(" LIMIT $limit")
        }
        return readableDatabase.rawQuery(sql, args.toTypedArray(), signal)
    }
}

private fun StudyGame.annotationText(): String = root.flow().flatMap { node ->
    sequenceOf("C", "GC", "N", NOTE).flatMap { node.values(it).asSequence() }
}.filter(String::isNotBlank).joinToString("\n") { folded(it) }
