package cn.izis.izisbridge

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class StudyLibraryTest {
    @Test fun reconcilesNotesAndPreservesAbandonedAndPersonalVariations() {
        val fresh = "(;SZ[9];B[aa];W[bb];B[cc])"
        val notes = "(;SZ[9]RE[B+R];B[aa]IZISNOTE[shared](;W[dd]IZISNOTE[discarded by live undo])(;W[ee]IZISVAR[1]IZISNOTE[personal]))"
        val (game, path) = requireNotNull(reconcileGame(fresh, notes, listOf(0, 1)))
        assertEquals(listOf("", "aa", "bb", "cc"), game.main().map { it["B"].ifEmpty { it["W"] } }.toList())
        assertEquals("shared", game.main().drop(1).first()["IZISNOTE"])
        assertEquals(listOf(0, 2), path)
        assertEquals("personal", game.node(path)["IZISNOTE"])
        assertEquals("discarded by live undo", game.node(listOf(0, 1))["IZISNOTE"])
        assertEquals("", game.root["RE"])
    }

    @Test fun newestFirstSortsLocalAndOgsGamesFromTheSameDay() {
        val metadata = JSONObject().put("DT", "2026-11-23")
        val ogs = LibraryGame("ogs-123", LibrarySource.OGS, metadata, null)
        val earlier = LibraryGame("izis-earlier", LibrarySource.IZIS, metadata, null,
            JSONObject().put("saved_at", 1_795_416_000_000L))
        val later = LibraryGame("izis-later", LibrarySource.IZIS, metadata, null,
            JSONObject().put("saved_at", 1_795_419_600_000L))

        assertEquals(listOf(later, earlier, ogs), listOf(earlier, ogs, later).sortedWith(newestLibraryGamesFirst))
    }
}
