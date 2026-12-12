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
        assertEquals("White won by time · You lost", readableResult("W+T", "B"))
        assertEquals("Draw", readableResult("0", null))
        assertEquals("Black +3.5", readableResult("B+3.5", null))
    }

    @Test fun onlyPlainAbandonedMatchesAreHidden() {
        fun match(extra: String) = LibraryGame("id", LibrarySource.IZIS, JSONObject(),
            StudyGame(readSgf("(;SZ[9]$extra)").single()), JSONObject())
        assertTrue(match("").abandoned)
        for (setup in listOf("AB[cc]", "C[Note]", "HA[2]", "RE[W+R]", ";B[dd]")) assertFalse(match(setup).abandoned)
        assertFalse(match("").copy(overlay = JSONObject().put("favorite", true)).abandoned)
    }
}
