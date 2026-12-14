package cn.izis.izisbridge

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.charset.Charset
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StudyDeviceTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val input = File(target.filesDir, "study-test-fixtures")

    private fun isolated(test: (StudyLibrary, File) -> Unit) {
        val prefix = UUID.randomUUID().toString()
        val directory = File(target.cacheDir, prefix)
        val context = object : ContextWrapper(target) {
            override fun getFilesDir() = directory
            override fun getCacheDir() = directory
            override fun getSharedPreferences(name: String, mode: Int) =
                target.getSharedPreferences("$prefix-$name", mode)
        }
        val library = StudyLibrary(context, GameStore(context))
        try { test(library, directory) }
        finally {
            library.historical.close()
            directory.deleteRecursively()
            target.deleteSharedPreferences("$prefix-game_labels")
            target.deleteSharedPreferences("$prefix-study_sources")
        }
    }

    @Test fun libraryPreviewsFollowSavesAndStayLocal() = isolated { library, directory ->
        val sgf = "(;SZ[9];B[ee];W[cc])"
        library.import(sgf.toByteArray(), LibrarySource.CWI, false)
        val entry = library.indexed(HistoricalFilter(), 0).single()
        val board = requireNotNull(library.preview(entry))
        assertEquals(2, board.count { it != 0 })
        val cache = File(directory, "library-boards").listFiles()!!.single()
        assertEquals(81L, cache.length())
        assertNull(library.preview(LibraryGame("cwi-online", LibrarySource.CWI, entry.metadata, null)))
        library.update(entry, "sgf", "(;SZ[9];B[cc])")
        assertEquals(1, library.preview(library.indexed(HistoricalFilter(), 0).single())!!.count { it != 0 })

        val saved = JSONObject("""{"path":[0],"players":{},"sgf":"$sgf"}""")
        val match = LibraryGame("match", LibrarySource.IZIS, saved, StudyGame(readSgf(sgf).single()), saved)
        assertEquals(1, library.preview(match)!!.count { it != 0 })
        saved.getJSONArray("path").put(0)
        assertArrayEquals(board, library.preview(match.copy()))
    }

    @Test fun cursorMovesDoNotRewriteTheAnnotatedDocument() = isolated { library, directory ->
        val annotation = "save once ".repeat(10_000)
        library.import("(;SZ[9]C[$annotation];B[ee];W[cc])".toByteArray(), LibrarySource.SGF, true)
        // The same APK measures the pre-upgrade implementation with its older method signature.
        fun records(): List<*> {
            val method = StudyLibrary::class.java.declaredMethods.first { it.name == "all" }
            val args = when (method.parameterCount) {
                0 -> emptyArray()
                1 -> arrayOf({})
                else -> arrayOf(null, {})
            }
            return method.invoke(library, *args) as List<*>
        }
        val entry = records().single() as LibraryGame
        val document = File(directory, "study-library/${entry.id}.json")
        val before = document.readBytes()
        val originalTime = document.lastModified()
        val review = StudyReview(entry, library)
        val start = System.nanoTime()
        repeat(100) { review.go(review.game.root.children.single()); review.go(review.game.root) }
        review.go(review.game.root.children.single())
        val latency = (System.nanoTime() - start) / 1_000_000
        val cursor = File(directory, "study-library/${entry.id}.cursor")
        android.util.Log.i("SmartGo07Perf", "201 transitions ${latency}ms, document ${before.size} → ${document.length()} bytes, cursor ${cursor.length()} bytes")
        assertArrayEquals(before, document.readBytes())
        assertEquals(originalTime, document.lastModified())
        assertTrue(cursor.length() in 1..140)
        assertEquals(listOf(0), savedPath(records().single() as LibraryGame))
    }

    @Test fun groupsSourceVersionsBeforePagingAndSearchesOfflineNotes() = isolated { library, _ ->
        val moves = (0..11).joinToString("") { i -> ";${if (i % 2 == 0) "B" else "W"}[${'a' + i % 9}${'a' + i / 9}]" }
        val first = "(;SZ[9]GN[Same newer]DT[2003]$moves;B[ee])"
        val last = "(;SZ[9]GN[Same older]DT[1998]$moves(;B[ee]C[Unique archive nested])(;B[ff]))"
        library.import(first.toByteArray(), LibrarySource.ELF, false)
        library.import(last.toByteArray(), LibrarySource.GOGOD, false)
        repeat(42) { i ->
            library.import("(;SZ[9]DT[2001]GN[Archive $i];B[ee])".toByteArray(), LibrarySource.CWI, false)
        }
        library.import("(;SZ[9]GN[Personal]DT[2002];B[ee])".toByteArray(), LibrarySource.SGF, true)
        val local = library.all()
        val firstPage = library.page(HistoricalFilter(), 0, local, true) { fail("Unexpected read failure") }
        val nextPage = library.page(HistoricalFilter(), 1, local, true) { fail("Unexpected read failure") }
        assertEquals(listOf("Same newer", "Same older"), firstPage.first().map { it.title })
        assertEquals("Personal", firstPage[1].single().title)
        assertEquals(firstPage.last().single().id, nextPage.first().single().id)
        assertEquals(4, nextPage.size)
        val found = library.page(HistoricalFilter(search = "unique archive nested"), 0, local, true) {}.single().single()
        val reopened = requireNotNull(library.materialized(found))
        val review = StudyReview(reopened, library)
        review.note("Café review annotation")
        assertEquals(found.id, library.page(HistoricalFilter(search = "café review"), 0, local, true) {}.single().single().id)
        val overlay = requireNotNull(library.materialized(library.indexed(HistoricalFilter(search = "café review"), 0).single()))
        assertEquals("Café review annotation", overlay.game!!.root[NOTE])
    }

    @Test fun cancelledLibraryQueryLeavesLatestSearchAndCollectionUsable() = isolated { library, _ ->
        val game = "(;GM[1]FF[4]SZ[9]PB[Kitani]PW[Go Seigen];B[ee]C[reviewed position])"
        library.import(game.toByteArray(), LibrarySource.CWI, false)
        val old = android.os.CancellationSignal().apply { cancel() }
        val obsolete = runCatching { library.page(HistoricalFilter(search = "Ki"), 0, emptyList(), true, old) {} }
        assertTrue(obsolete.exceptionOrNull() is android.os.OperationCanceledException)
        val latest = library.page(HistoricalFilter(search = "Kitani"), 0, emptyList(), true) {}
        val cleared = library.page(HistoricalFilter(), 0, emptyList(), true) {}
        assertEquals(latest.single().single().id, cleared.single().single().id)
        assertTrue(library.page(HistoricalFilter(favorite = true), 0, emptyList(), true) {}.isEmpty())
    }

    @Test fun rejectsAggregateExpandedBytesIncludingSkippedFiles() {
        val bytes = java.io.ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("ignored.txt"))
            zip.write(ByteArray(20))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("record.sgf"))
            zip.write("(;SZ[9])".toByteArray())
            zip.closeEntry()
        }
        assertThrows(IllegalArgumentException::class.java) {
            readHistoricalArchive(bytes.toByteArray().inputStream(), {}, expandedLimit = 24) { fail("Budget exceeded") }
        }
        assertThrows(IllegalArgumentException::class.java) {
            readHistoricalArchive(bytes.toByteArray().inputStream(), {}, memberLimit = 1) { fail("Too many entries") }
        }
    }

    @Test fun liveHistoricalRecordsKeepSourceVersionsAndOfflineEdits() = isolated { library, _ ->
        val directory = File(input, "historical")
        val cwi = File(directory, "cwi.sgf")
        val elf = File(directory, "elf.sgf")
        assumeTrue(cwi.isFile && elf.isFile)
        val collections = CwiCatalog.collections(File(directory, "index.html").readText())
        val player = collections.single { it.title == "Go Seigen" }
        val tournament = collections.single { it.title == "Meijin" && it.tournament }
        val outcomes = CwiCatalog.games(tournament, File(directory, "tournament.html").readText())
        assertTrue(outcomes.any { it.optString("participants").contains("Otake Hideo") && it.optString("DT") == "1976" })
        val rows = CwiCatalog.games(player, File(directory, "player.html").readText())
        library.historical.index(player, rows)
        val query = HistoricalFilter(search = "1933-03-29", source = LibrarySource.CWI)
        val remote = library.indexed(query, 0).single()
        assertFalse(remote.offline)
        assertNull(library.materialized(remote))
        val loaded = library.learn(remote, StudyGame(readSgf(cwi.readBytes()).single()))
        assertEquals("Kitani Minoru", loaded.meta("PW"))
        assertEquals("B+R", loaded.meta("RE"))
        assertEquals(19, loaded.size)
        library.update(loaded, "favorite", true)
        library.historical.index(player, rows)
        val favorite = library.indexed(HistoricalFilter(favorite = true, flag = "Offline"), 0).single()
        val reopened = requireNotNull(library.materialized(favorite))
        assertTrue(reopened.favorite && reopened.offline)
        library.update(reopened, "mine", true)
        assertEquals(reopened.id, library.indexed(HistoricalFilter(mine = true), 0).single().id)
        val review = StudyReview(reopened, library)
        library.update(reopened, "title", "My annotated CWI match")
        review.note("Indexed source kept its notes")
        val renamed = library.indexed(HistoricalFilter(search = "annotated CWI", player = "Kitani"), 0).single()
        assertEquals("Indexed source kept its notes", library.materialized(renamed)!!.game!!.root[NOTE])
        assertEquals(1, library.import(elf.readBytes(), LibrarySource.ELF, false, "SmartGo / ELF"))
        val historical = library.indexed(HistoricalFilter(source = LibrarySource.ELF, flag = "Any AI analysis"), 0).single()
        val analyzed = library.materialized(historical)!!.game!!
        assertTrue(analyzed.elf)
        assertEquals("ELF OpenGo", recordedAnalysis(analyzed, analyzed.root).first().engine)
        assertTrue(analyzed.root.flow().count { it.children.size > 1 } > 50)
    }

    @Test fun archiveImportIsAtomicOnCancellationAndKeepsDistinctAnnotations() = isolated { library, _ ->
        val bytes = java.io.ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((file, sgf) in listOf("one.sgf" to "(;SZ[9]PB[Player A]PW[Player B]DT[1943-02]EV[Title];B[ee])",
                "../another.sgf" to "(;SZ[9]PB[Player A]PW[Player B]DT[1943-02]EV[Title]C[Annotated];B[ee])",
                "broken.sgf" to "invalid")) {
                zip.putNextEntry(ZipEntry(file)); zip.write(sgf.toByteArray()); zip.closeEntry()
            }
        }
        var cancel = false
        assertThrows(CancellationException::class.java) {
            library.historical.importArchive(LibrarySource.GOGOD, bytes.toByteArray().inputStream(), "GoGoD",
                { if (cancel) throw CancellationException() }, { cancel = true })
        }
        assertTrue(library.indexed(HistoricalFilter(source = LibrarySource.GOGOD), 0).isEmpty())
        val result = library.historical.importArchive(LibrarySource.GOGOD, bytes.toByteArray().inputStream(), "GoGoD", {}, {})
        assertEquals(ArchiveResult(2, 1, 0), result)
        val rows = library.indexed(HistoricalFilter(source = LibrarySource.GOGOD, period = "1943", event = "Title"), 0)
        assertEquals(2, rows.size)
        assertEquals(1, rows.count { it.comments })
    }

    @Test fun publishedCwiTarImportsWithPagedOfflineResults() = isolated { library, _ ->
        val archive = File(input, "historical/go_seigen.tgz")
        assumeTrue(archive.isFile)
        val result = archive.inputStream().use {
            library.historical.importArchive(LibrarySource.CWI, it, "Andries Brouwer / CWI", {}, {})
        }
        assertTrue(result.added > 700)
        val query = HistoricalFilter(source = LibrarySource.CWI, flag = "Offline")
        val first = library.indexed(query, 0)
        val second = library.indexed(query, LIBRARY_PAGE)
        assertEquals(LIBRARY_PAGE + 1, first.size)
        assertEquals(first.last().id, second.first().id)
        assertTrue(library.materialized(first.first())!!.offline)
    }

    @Test fun androidCharsetsKeepMultibyteDelimitersInsideValues() {
        val samples = listOf("Shift_JIS" to "表ゾ", "windows-31j" to "表ゾ①", "Big5" to "許",
            "GBK" to "乗", "GB18030" to "乗𠀀", "EUC-JP" to "日本語", "EUC-KR" to "한글", "MS949" to "똠")
        val bytes = samples.fold(byteArrayOf()) { collection, (name, value) ->
            val charset = Charset.forName(name)
            val sgf = "(;C[$value]CA[$name]XX[unknown];B[aa])"
            assertTrue(name, charset.newEncoder().canEncode(sgf))
            collection + sgf.toByteArray(charset)
        }
        val roots = readSgf(bytes)
        assertEquals(samples.size, roots.size)
        for ((root, sample) in roots.zip(samples)) {
            assertEquals(2, root.flow().count())
            assertEquals(sample.second, root["C"])
            assertEquals("unknown", root["XX"])
            assertEquals(listOf(0), root.children.single().path())
            assertEquals("aa", root.children.single()["B"])
        }
    }

    @Test fun completeOriginalCwiArchiveImportsAndOpensFromLibrary() = isolated { library, directory ->
        val archive = File(input, "historical/games.tgz")
        assumeTrue("Place the public CWI games.tgz in study-test-fixtures/historical", archive.isFile)
        val filter = HistoricalFilter(source = LibrarySource.CWI, flag = "Offline")
        var checked = 0
        assertThrows(CancellationException::class.java) {
            archive.inputStream().use {
                library.historical.importArchive(LibrarySource.CWI, it, "CWI",
                    { if (checked >= 1_000) throw CancellationException() }, { count -> checked = count })
            }
        }
        assertEquals(1_000, checked)
        assertTrue(library.indexed(filter, 0).isEmpty())

        val runtime = Runtime.getRuntime()
        val baselinePss = android.os.Debug.getPss()
        var peakPss = baselinePss
        var peakHeap = 0L
        val start = android.os.SystemClock.elapsedRealtime()
        val imported = archive.inputStream().use {
            library.historical.importArchive(LibrarySource.CWI, it, "Andries Brouwer / CWI", {}) { count ->
                checked = count
                if (count % 1_000 == 0) {
                    peakPss = maxOf(peakPss, android.os.Debug.getPss())
                    peakHeap = maxOf(peakHeap, runtime.totalMemory() - runtime.freeMemory())
                }
            }
        }
        val elapsed = android.os.SystemClock.elapsedRealtime() - start
        assertEquals(99_043, checked)
        assertEquals(ArchiveResult(97_833, 20, 1_190), imported)
        library.historical.readableDatabase.rawQuery("SELECT count(*) FROM games WHERE source = 'CWI'", null).use {
            assertTrue(it.moveToFirst())
            assertEquals(imported.added, it.getInt(0))
        }
        android.util.Log.i("SmartGoCwi", "checked=$checked added=${imported.added} duplicates=${imported.existing} " +
            "invalid=${imported.skipped} elapsedMs=$elapsed baselinePssKiB=$baselinePss peakPssKiB=$peakPss " +
            "peakManagedHeapBytes=$peakHeap maxManagedHeapBytes=${runtime.maxMemory()} " +
            "databaseBytes=${File(directory, "historical-index.db").length()}")

        val firstPage = library.page(filter, 0, library.all(), true) { fail("Unexpected Library read failure") }
        assertEquals(LIBRARY_PAGE + 1, firstPage.size)
        val search = filter.copy(search = "kitani", period = "1933-04", event = "First 10-game match Go versus Kitani")
        val matches = library.page(search, 0, emptyList(), true) { fail("Unexpected search failure") }
        val hit = matches.flatten().filter { it.meta("PB") == "Go Seigen" && it.meta("PW") == "Kitani Minoru" }
            .mapNotNull(library::materialized).first { it.game?.root?.get("RO") == "Game 1" }
        val review = StudyReview(hit, library)
        val move = review.game.root.children.single()
        assertEquals("pd", move["B"])
        review.go(move)
        assertEquals(1, review.position.count)
        android.util.Log.i("SmartGoCwi", "opened=${hit.title} event=${hit.meta("EV")} firstMove=${move["B"]}")
    }

    @Test fun languageChangeKeepsVariationAndReview() = isolated { library, _ ->
        assumeTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        library.import("(;SZ[9];B[ee](;W[dd])(;W[de]))".toByteArray(), LibrarySource.SGF, true)
        val record = library.all().single()
        val previous = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales()
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var review: StudyReview
            lateinit var node: StudyNode
            try {
                androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText(R.string.new_game))
                    .check(androidx.test.espresso.assertion.ViewAssertions.matches(androidx.test.espresso.matcher.ViewMatchers.isDisplayed()))
                scenario.onActivity {
                    it.go("Study")
                    it.studyUi.openReview(requireNotNull(it.service), record)
                    review = requireNotNull(it.studyUi.review)
                    node = review.children.single().children[1]
                    review.go(node)
                }
                for (language in listOf("zh-Hans", "en")) {
                    scenario.onActivity {
                        androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags(language))
                    }
                    scenario.onActivity {
                        assertEquals("Review", it.page)
                        assertSame(review, it.service!!.studyReview)
                        assertSame(node, it.studyUi.review!!.node)
                    }
                }
            } finally {
                scenario.onActivity { androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(previous) }
            }
        }
    }

    @Test fun discardingAnAiContinuationReturnsToTheSelectedDraft() = isolated { library, _ ->
        library.import("(;SZ[9];B[ee];W[dd])".toByteArray(), LibrarySource.SGF, true)
        val r = StudyReview(library.all().single(), library)
        val root = r.node
        r.play(r.game.coordinate("A1"))
        val setup = r.node
        r.play(r.game.coordinate("A2"), forceVariation = true)
        r.discardAiPlay(setup)
        assertSame(setup, r.node)
        assertTrue(r.children.isEmpty())
        assertEquals(1, r.position.count)
        r.go(root)
        r.play(r.game.coordinate("B1"))
        assertTrue(r.hasDrafts)
        r.go(root)
        assertEquals(3, r.children.size)
        r.resolve(true)
        assertEquals(3, StudyReview(library.all().single(), library).children.size)
    }

    @Test fun activeReviewLineAndAiUndoPreserveTheRecordedBranch() = isolated { library, _ ->
        library.import("(;SZ[9];B[ee](;W[dd];B[cc])(;W[de];B[cd]))".toByteArray(), LibrarySource.SGF, true)
        val review = StudyReview(library.all().single(), library)
        val fork = review.children.single()
        val selected = fork.children[1].children.single()
        review.go(selected)
        review.go(fork)
        assertEquals(listOf(review.game.root, fork, fork.children[1], selected), review.timeline())
        assertEquals(2, review.guidedMove?.color)
        review.mode = ReviewMode.GUESS
        assertEquals(listOf(review.game.root, fork), review.timeline())
        assertNull(review.guidedMove)
        review.hint = true
        assertEquals(2, review.guidedMove?.color)
        review.playingAgainstAi = true
        assertNull(review.guidedMove)
        review.play(review.game.coordinate("A1"), forceVariation = true)
        review.play(review.game.coordinate("A2"), forceVariation = true)
        assertTrue(review.canUndoAiPlay(2))
        review.undoAiPlay(2)
        assertSame(fork, review.node)
        assertEquals(2, fork.children.size)
        assertNull(review.temporary)
    }

    @Test fun elfLibraryReviewPersistenceAndPhysicalUndo() = isolated { library, _ ->
        val file = File(input, "elf.sgf")
        assumeTrue(file.isFile)
        val bytes = file.readBytes()
        library.import(bytes, LibrarySource.HISTORICAL, false)
        val entry = library.all().single()
        assertFalse(entry.mine)
        assertTrue(entry.comments)
        assertEquals("Complete AI", entry.analysis)
        assertTrue(entry.matches("Shusaku"))
        assertTrue(entry.matches("ear-reddening"))
        assertTrue(entry.matches("residence of Tsuji"))
        library.update(entry, "title", "Historical favorite")
        library.update(entry, "favorite", true)
        library.update(entry, "mine", true)
        val review = StudyReview(library.all().single(), library)
        assertEquals(ReviewMode.GUIDED, review.mode)
        val original = review.next!!
        val point = review.game.move(original)!!.point!!
        val physical = IntArray(361)
        fun sense(now: Long) = review.sensors(physical, now) { review.play(it) }
        sense(1000); sense(1800)
        physical[point] = 1
        sense(2000); sense(2800)
        assertSame(original, review.node)
        review.mode = ReviewMode.GUESS
        assertSame(original, review.node)
        sense(3000)
        review.go(review.game.root)
        sense(4000); sense(4800)
        assertTrue(review.correctionText.contains("Remove stone"))
        assertEquals(0, review.position.count)
        physical[point] = 0
        sense(5000); sense(5800)
        assertEquals(0, review.position.count)
        review.go(original)
        sense(6000); sense(6800)
        assertTrue(review.correctionText.contains("Restore black"))
        physical[point] = 1
        sense(7000); sense(7800)
        assertEquals(1, review.position.count)
        val alternate = review.position.board.indices.first { review.position.board[it] == 0 && review.children.none { n ->
            review.game.move(n)?.point == it
        } }
        review.play(alternate)
        assertTrue(review.insideTemporary)
        review.note("Keep this variation's note")
        review.resolve(true)
        review.play(null)
        assertNotNull(review.temporary)
        review.resolve(false)
        library.import(bytes, LibrarySource.HISTORICAL, false)
        val reopened = library.all().single()
        assertEquals("Historical favorite", reopened.title)
        assertTrue(reopened.favorite && reopened.mine)
        assertEquals("Ear-reddening game", reopened.meta("EV"))
        val saved = StudyReview(reopened, library)
        assertEquals("Keep this variation's note", saved.node[NOTE])
        assertEquals(2, saved.position.count)
        assertTrue(saved.node.children.isEmpty())
        val exported = StudyGame(readSgf(saved.game.root.sgf()).single())
        assertEquals("Keep this variation's note", exported.node(saved.node.path())[NOTE])
        assertTrue(exported.elf)
    }

    @Test fun guidedTakeoverAndJosekiTreatPrisonerRemovalAsPartOfPlacement() = isolated { library, _ ->
        library.import("(;SZ[9]PL[B]AW[ai][bi][cg]AB[ah][bh];B[ci])".toByteArray(), LibrarySource.SGF, true)
        val entry = library.all().single()
        for ((takeover, joseki) in listOf(false to false, true to false, false to true)) {
            val review = StudyReview(if (joseki) entry.copy(source = LibrarySource.JOSEKIPEDIA) else entry, library)
            review.go(review.game.root)
            review.playingAgainstAi = takeover
            review.routing(true, joseki)
            if (joseki) review.mode = ReviewMode.GUESS
            fun full(point: Int) = BoardPosition.fullPoint(point, 9)
            val physical = IntArray(361)
            review.position.board.forEachIndexed { p, color -> physical[full(p)] = color }
            val now = android.os.SystemClock.elapsedRealtime()
            var moves = 0
            fun sense(at: Long) = review.sensors(physical, at) { moves++; review.play(it, takeover) }
            sense(now - 1000); sense(now)
            if (joseki) { review.confirmColors(); sense(now + 1) }
            physical[full(2)] = 1
            physical[full(1)] = 0
            sense(now + 100)
            assertEquals("takeover=$takeover, joseki=$joseki", setOf(0, 1), review.pendingMove?.prisoners)
            assertNull(review.missingStone(physical))
            assertTrue(review.correctionText.isEmpty())
            physical[full(0)] = 0
            physical[full(20)] = 0
            sense(now + 200); sense(now + 900)
            assertEquals(0, moves)
            assertEquals(full(20), review.missingStone(physical))
            assertEquals("Restore white at C3", review.correctionText)
            physical[full(20)] = 2
            sense(now + 1000); sense(now + 1600); sense(now + 2200)
            assertEquals(1, moves)
            assertEquals(0, review.position.board[0])
            assertEquals(0, review.position.board[1])
        }
    }

    @Test fun sequencePreviewIsIsolatedAndValidatesRepeatedPoints() = isolated { library, _ ->
        val entry = library.study()
        val original = entry.game!!.root.sgf()
        val preview = StudyReview(entry, library, preview = true)
        val line = preview.sequence(org.json.JSONArray(listOf("D4", "pass", "Q16")))
        assertEquals(4, line.size)
        assertEquals(3, preview.position.count)
        assertTrue(runCatching { preview.sequence(org.json.JSONArray(listOf("D4"))) }.isFailure)
        preview.go(line.first())
        assertEquals(0, preview.position.count)
        assertEquals(original, library.study().game!!.root.sgf())
    }

    @Test fun recommendationsPreservePassOrderAndSeparatePages() = isolated { library, _ ->
        val r = StudyReview(library.study(), library)
        val children = org.json.JSONArray()
        for (i in 0..14) children.put(JSONObject().put("_id", i + 2).put("_mtype", if (i == 0 || i == 14) 0 else 1)
            .put("B", if (i == 0) "" else "${'a' + i}d").put("C", "Explanation $i"))
        mergeJoseki(r.node, JSONObject().put("_id", 1).put("_children", children))
        val options = josekiOptions(r)
        assertNull(options.first().move.point)
        assertEquals(15, options.single { it.highlighted }.number)
        assertEquals("Explanation 14", options.last().node["C"])
        assertEquals(0x000006, options[1].rgb)
        r.node.children.removeAt(14)
        assertEquals(2, josekiOptions(r).single { it.highlighted }.number)
        r.mode = ReviewMode.GUESS
        assertTrue(josekiOptions(r).isEmpty())
    }

    @Test fun everyDownloadedJosekiContinuationAndOccupancyCorrection() = isolated { library, _ ->
        val directory = File(input, "josekipedia")
        val start = File(directory, "69108.json")
        assumeTrue(start.isFile)
        val review = StudyReview(library.study(), library)
        val game = review.game
        fun load(node: StudyNode) {
            val raw = JSONObject(File(directory, "${node[JOSEKI]}.json").readText())
            mergeJoseki(node, raw)
            val children = raw.optJSONArray("_children")
            assertEquals((0 until (children?.length() ?: 0)).map { children!!.getJSONObject(it).getLong("_id").toString() },
                node.children.map { it[JOSEKI] })
        }
        load(game.root)
        val star = game.root.children.single { it[JOSEKI] == "40" }
        load(star)
        val anchor = star.children.single { it[JOSEKI] == "69108" }
        var forks = 0
        var explanations = 0
        fun checkTree(node: StudyNode): Int {
            load(node)
            if (node.children.size > 1) forks++
            if (node["C"].isNotBlank()) explanations++
            assertNotNull(josekiClass(node))
            game.position(node)
            return 1 + node.children.sumOf(::checkTree)
        }
        assertEquals(27, checkTree(anchor))
        assertTrue(forks > 0 && explanations > 0)
        review.go(anchor)
        assertEquals(2, review.position.count)
        review.note("A separate study note")
        review.routing(true, true)
        val occupied = IntArray(361) { if (review.position.board[it] == 0) 0 else 1 }
        val now = android.os.SystemClock.elapsedRealtime()
        review.sensors(occupied, now - 1000) { fail("Correction must never play a move") }
        review.sensors(occupied, now) { fail("Correction must never play a move") }
        assertTrue(review.physicalMessage.contains("Confirm colors"))
        review.confirmColors()
        review.sensors(occupied, now + 1) { fail("Matching board must never play a move") }
        val next = anchor.children.first()
        review.mode = ReviewMode.GUESS
        review.go(next)
        review.go(anchor)
        review.sensors(occupied, now + 900) { fail("Undo correction must never play a move") }
        assertTrue(review.physicalMessage.contains("Confirm colors"))
        assertEquals("A separate study note", StudyReview(library.study(), library).node[NOTE])
        assertEquals(19, game.query(review.position, 2).getInt("boardXSize"))
    }
}
