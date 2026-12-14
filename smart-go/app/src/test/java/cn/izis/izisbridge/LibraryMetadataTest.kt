package cn.izis.izisbridge

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LibraryMetadataTest {
    @Test fun passAndBranchCountsUseSelectedHistory() {
        val game = StudyGame(readSgf("(;SZ[9];B[](;W[ab])(;W[bc];B[cc]))").single())
        val entry = LibraryGame("id", LibrarySource.SGF, JSONObject(), game)
        assertEquals(2, entry.moveCount)
        assertFalse(entry.resumable)
        val match = entry.copy(legacy = JSONObject("""{"path":[0,1,0],"players":{}}"""))
        assertTrue(match.resumable)
        assertEquals(3, match.moveCount)
        assertArrayEquals(game.position(game.node(listOf(0, 1, 0))).board, match.recordedBoard())
        val finished = match.copy(legacy = JSONObject("""{"path":[0],"result":"W+R"}"""))
        assertArrayEquals(entry.recordedBoard(), finished.recordedBoard())
        assertEquals(2, finished.moveCount)
        assertEquals("White won by time · You lost", readableResult("W+T", "B", ::english))
        assertEquals("Draw", readableResult("0", null, ::english))
        assertEquals("Black +3.5", readableResult("B+3.5", null, ::english))
    }

    @Test fun recordedBoardIgnoresReviewCursorAndReplaysCapturesSetupAndPasses() {
        for (size in listOf(9, 13, 19)) {
            val game = StudyGame(readSgf("(;SZ[$size]HA[2]AB[cc][gg]AW[aa];B[ba];W[];B[ab];AE[gg]AW[dd:de](;W[ee];B[];W[ff]IZISVAR[1])(;W[hh]))").single())
            val record = LibraryGame("id", LibrarySource.SGF, JSONObject(), game,
                overlay = JSONObject("""{"position":[0]}"""))
            val expected = IntArray(size * size)
            for (p in listOf("cc", "ba", "ab")) expected[game.point(p)!!] = 1
            for (p in listOf("dd", "de", "ee")) expected[game.point(p)!!] = 2
            assertArrayEquals(expected, record.recordedBoard())
            val study = record.copy(source = LibrarySource.JOSEKIPEDIA)
            assertArrayEquals(game.position(game.node(listOf(0))).board, study.recordedBoard())
            val variation = record.copy(legacy = JSONObject("""{"path":[0,0,0,0,0,0,0],"players":{}}"""))
            expected[game.point("ff")!!] = 2
            assertArrayEquals(expected, variation.recordedBoard())
        }
    }

    @Test fun standalonePersonalLineIncludesItsLastMove() {
        val game = StudyGame(readSgf("(;SZ[9]IZISVAR[1];B[cc]IZISVAR[1];W[ff]IZISVAR[1])").single())
        val record = LibraryGame("id", LibrarySource.SGF, JSONObject(), game)
        assertEquals(2, record.moveCount)
        assertEquals(2, record.recordedBoard()[game.point("ff")!!])
    }

    @Test fun onlyPlainAbandonedMatchesAreHidden() {
        fun match(extra: String) = LibraryGame("id", LibrarySource.IZIS, JSONObject(),
            StudyGame(readSgf("(;SZ[9]$extra)").single()), JSONObject())
        assertTrue(match("").abandoned)
        for (setup in listOf("AB[cc]", "C[Note]", "HA[2]", "RE[W+R]", ";B[dd]")) assertFalse(match(setup).abandoned)
        assertFalse(match("").copy(overlay = JSONObject().put("favorite", true)).abandoned)
    }
}
