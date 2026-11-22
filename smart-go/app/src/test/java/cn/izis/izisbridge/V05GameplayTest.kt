package cn.izis.izisbridge

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class V05GameplayTest {
    @Test fun earlyPrisonersAndBoardCoordinates() {
        val game = GoGame(9)
        listOf(9, 0, 10, 1).forEach { game.play(it) }
        val point = 2
        val state = PhysicalPosition()
        fun full(board: IntArray) = IntArray(361).also { grid ->
            board.forEachIndexed { p, v -> grid[BoardPosition.fullPoint(p, 9)] = v }
        }
        val before = full(game.board)
        state.accept(before, "before")
        state.observe(before, 1000)
        state.observe(before, 1600)
        val partial = before.copyOf()
        partial[BoardPosition.fullPoint(point, 9)] = 1
        partial[BoardPosition.fullPoint(0, 9)] = 0
        state.observe(partial, 1700)
        assertNull(state.proposal(1, 9, 2299, allowRemoved = true))
        assertEquals(point, state.proposal(1, 9, 2300, allowRemoved = true))
        val after = game.after(point)
        assertEquals(0, after[0])
        assertEquals(0, after[1])
        game.play(point)
        assertEquals(setOf(0, 1), game.lastCaptured())
        assertEquals(2, game.captures()[1])
        state.accept(full(game.board), "after")
        assertFalse(state.ready(2300))
        state.observe(full(game.board), 2400)
        assertTrue(state.ready(3000))
        game.undo()
        assertEquals(0, game.captures()[1])
    }

    @Test fun chosenRulesAndResultSurviveReplay() {
        for (rules in GameRules.values()) {
            val game = GoGame(9, komi = 6.5, rules = rules)
            listOf(9, 0, 10, 1, 2, 80, null, null).forEach { game.play(it) }
            game.finish(emptySet(), emptySet())
            val score = game.finalScore!!
            assertEquals(2, score.black.captured)
            assertEquals(if (rules == GameRules.JAPANESE) 4.0 else 5.0, score.black.total(rules), 0.0)
            val restored = GoGame.restore(game.json())
            assertArrayEquals(game.board, restored.board)
            assertEquals(rules, restored.rules)
            assertEquals(score, restored.finalScore)
            assertEquals(score.result, restored.result)
            assertTrue(restored.sgf().contains("RU[${rules.sgf}]"))
            assertTrue(restored.sgf().contains("RE[${score.result}]"))
            assertEquals(rules.engine, restored.query().getString("rules"))
        }
    }

    @Test fun japaneseAgreedSekiEyeIsNeutral() {
        val game = GoGame(9, komi = 0.0, rules = GameRules.JAPANESE)
        listOf(9, 80, 1, 79, 11, 78, 19, 77).forEach { game.play(it) }
        assertEquals(2, game.breakdown().black.territory)
        assertEquals(1, game.breakdown(neutral = setOf(10)).black.territory)
    }

    @Test fun policyPlacesAndPassAreRawProbabilities() {
        val raw = MutableList(82) { -1.0 }
        raw[0] = .72; raw[1] = .18; raw[81] = .10
        val results = policyCandidates(JSONObject().put("policy", JSONArray(raw)), 9, IntArray(81))!!
        assertEquals(listOf(PolicyCandidate(72, .72), PolicyCandidate(73, .18), PolicyCandidate(null, .10)), results)
    }
}
