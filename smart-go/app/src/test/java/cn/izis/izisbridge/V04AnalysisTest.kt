package cn.izis.izisbridge

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class V04AnalysisTest {
    @Test fun timerActionsAndDebounceAreIndependent() {
        val buttons = ClockButtons()
        assertEquals(BoardAnalysis.BEST, buttons.action("~WTK#", 1000))
        assertEquals(BoardAnalysis.POLICY, buttons.action("~WKY#", 1001))
        assertEquals(BoardAnalysis.QUALITY, buttons.action("~BKY#", 1002))
        assertEquals(BoardAnalysis.OWNERSHIP, buttons.action("~BTK#", 1003))
        assertNull(buttons.action("~BTK#", 1100))
        assertEquals(BoardAnalysis.OWNERSHIP, buttons.action("~BTK#", 1400))
        assertNull(buttons.action("~WTK#extra", 2000))
    }

    @Test fun policyOwnershipAndSearchedQualityUseDifferentFields() {
        val board = IntArray(81)
        val result = JSONObject().put("policy", JSONArray(List(82) { if (it == 0) 0.8 else -1 }))
            .put("ownership", JSONArray(List(81) { if (it == 0) -0.9 else 0 }))
            .put("moveInfos", JSONArray("""[{"move":"B1","visits":3,"scoreLead":4},{"move":"C1","visits":6,"scoreLead":0},{"move":"D1","visits":1,"scoreLead":-4}]"""))
        assertEquals(listOf(72), analysisMarks(BoardAnalysis.POLICY, result, 9, "W", board)!!.map { it.point })
        assertEquals(0x080808, analysisMarks(BoardAnalysis.OWNERSHIP, result, 9, "W", board)!!.single().rgb)
        val quality = analysisMarks(BoardAnalysis.QUALITY, result, 9, "W", board)!!
        assertEquals(listOf(1, 2), quality.map { it.point })
        assertTrue(quality[1].weight > quality[0].weight)
        board[72] = 2
        assertTrue(analysisMarks(BoardAnalysis.OWNERSHIP, result, 9, "W", board)!!.isEmpty())
        assertNull(analysisMarks(BoardAnalysis.OWNERSHIP, JSONObject(), 9, "B", board))
        val root = JSONObject().put("winrate", .25).put("scoreLead", -3.5).put("currentPlayer", "W")
        val winrate = winrateText(JSONObject().put("rootInfo", root))
        assertTrue(winrate.contains("Black 25") && winrate.contains("White 75") && winrate.contains("White +3"))
    }

    @Test fun validatesRanksProviderUrlsAndBrightness() {
        assertEquals(16, rankNumber("16k"))
        assertEquals(7, rankNumber(" 7K "))
        assertEquals(0, rankNumber("1d"))
        assertEquals(-2, rankNumber("3d"))
        assertThrows(IllegalArgumentException::class.java) { rankNumber("0k") }
        assertThrows(IllegalArgumentException::class.java) { validateKifubaraUrl("wss://kifubara.app.example/ws/katago/fake") }
        assertThrows(IllegalArgumentException::class.java) { validateCloudCredential("desktop-pairing-key") }
        assertEquals("r000g006b000", LedController.color(0x000800, 6))
        assertEquals("r000g008b000", LedController.color(0x000800, 8))
        assertFalse(LedController.allowed("~SHP001,r000g009b000,1#"))
    }

    @Test fun sparseQualityUsesSearchedScoresAndWinrateFollowsTheSavedPosition() {
        val values = JSONArray("""[{"move":"B1","visits":0,"scoreLead":100},{"move":"C1","visits":1,"scoreLead":2},
            {"move":"D1","visits":1,"scoreLead":-1}]""")
        val moves = searchedMoves(values, 9, "B", IntArray(81))
        assertNull(moves[0].loss)
        assertEquals(0.0, moves[1].loss!!, 0.0)
        assertEquals(3.0, moves[2].loss!!, 0.0)
        val game = GoGame(9)
        game.play(40)
        game.winrates.putAll(mapOf(0 to .53, 1 to .62))
        val restored = GoGame.restore(game.json())
        assertEquals(game.winrates, restored.winrates)
        restored.undo()
        assertEquals(mapOf(0 to .53), restored.winrates)
    }
}
