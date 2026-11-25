package cn.izis.izisbridge

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class StudyGameTest {
    @Test fun rankedAnalysisCandidatesKeepScreenAndBoardColorsAligned() {
        val game = StudyGame(readSgf("(;SZ[9]AW[aa]PL[W])").single())
        val result = JSONObject("""{"moveInfos":[{"move":"A9"},{"move":"E5","winrate":0.3,"visits":50},
            {"move":"D5","winrate":0.4,"visits":8},{"move":"E5"},{"move":"pass","winrate":0.5,"visits":2}]}""")
        val candidates = studyCandidates(game, game.position(game.root), BoardAnalysis.BEST, StudyEvaluation("Test", result))
        assertEquals(listOf("E5", "D5", "pass"), candidates.map { it.coordinate })
        assertEquals(listOf(1, 2, 3), candidates.map { it.rank })
        assertEquals(listOf(0x000800, 0x000008, 0x000008), candidates.map { it.ledRgb })
        assertNotEquals(candidates[0].screenRgb, candidates[1].screenRgb)
        assertNull(candidates[2].point)
    }

    @Test fun variationTreeKeepsMainLineAndNestedAlternativesConnected() {
        val game = StudyGame(readSgf("(;SZ[9];B[ee](;W[df];B[cd])(;W[ed](;B[dd])(;B[ff])))").single())
        val fork = game.root.children.single()
        val alternate = fork.children[1]
        val selected = alternate.children[1]
        val layout = variationLayout(game.root, selected, concealFuture = false)

        assertTrue(layout.hasVariation)
        assertEquals(listOf(4, 2, 1), layout.rows.map { it.size })
        assertSame(selected, layout.selected.node)
        assertSame(alternate, layout.selected.parent!!.node)
        assertEquals(3, layout.selected.move)
        assertEquals(1, layout.selected.color)
        assertEquals(2, layout.forks.size)

        val concealed = variationLayout(game.root, fork, concealFuture = true)
        assertEquals(listOf(game.root, fork), concealed.cells.map { it.node })
        assertFalse(concealed.hasVariation)
        val personal = game.add(fork, GoMove(2, game.coordinate("A1")))
        assertTrue(variationLayout(game.root, personal, concealFuture = true).hasVariation)
    }

    @Test fun reviewCaptureTotalsFollowTheSelectedLine() {
        val game = StudyGame(readSgf("(;SZ[5]AB[ba][ab][cb]AW[bb](;B[bc])(;B[ee]))").single())
        assertArrayEquals(intArrayOf(0, 1, 0), game.position(game.root.children[0]).captures)
        assertArrayEquals(intArrayOf(0, 0, 0), game.position(game.root.children[1]).captures)
    }

    @Test fun sgfGrammarPreservesSetupPassAndCustomProperties() {
        val sample = "(;GM[1]FF[4]SZ[9]AB[aa:ab]AW[bb]PL[W]XX[a\\:b][c]C[line 1\nline 2 \\]];W[];AE[ab]PL[B](;B[cc]C[one])(;B[dd]C[two]))"
        val root = readSgf(sample).single()
        val result = StudyGame(root)
        val parent = root.children.single().children.single()
        val left = result.position(parent.children[0])
        val right = result.position(parent.children[1])
        assertEquals(1, left.board[result.point("aa")!!])
        assertEquals(0, left.board[result.point("ab")!!])
        assertEquals(1, left.board[result.point("cc")!!])
        assertEquals(0, right.board[result.point("cc")!!])
        assertEquals(2, right.count)
        assertEquals("W", result.query(right, 64).getJSONArray("initialStones").getJSONArray(0).getString(0))
        assertEquals(listOf("a\\:b", "c"), readSgf(root.sgf()).single().properties["XX"])
        assertEquals("line 1\nline 2 ]", readSgf(root.sgf()).single()["C"])
        assertEquals(root.sgf(), readSgf(root.sgf()).single().sgf())
    }

    @Test fun realElfRecordRoundTripsAllBranchesAndAnalysis() {
        val fixture = System.getenv("IZIS_ELF_TEST_FILE")
        assumeTrue("The rights-holder’s downloadable record is a local fixture", fixture != null)
        val game = StudyGame(readSgf(File(fixture!!).readBytes()).single())
        assertEquals("Yasuda Shusaku", game.root["PB"])
        assertEquals("Inoue Genan Inseki", game.root["PW"])
        assertEquals("Ear-reddening game", game.root["EV"])
        assertTrue(game.elf)
        assertTrue(game.root.flow().count { it.children.size > 1 } > 50)
        val main = game.main().toList()
        assertTrue(main.size > 200)
        assertEquals("ELF OpenGo", recordedAnalysis(game, main[1]).first().engine)
        assertTrue(recordedAnalysis(game, main[1]).first().result.getJSONArray("moveInfos").length() > 1)
        for (node in main) {
            val position = game.position(node)
            assertEquals(position.next, if (position.moves.isEmpty()) position.initialPlayer else 3 - position.moves.last().color)
        }
        val roundTrip = StudyGame(readSgf(game.root.sgf()).single())
        assertEquals(game.root.flow().count(), roundTrip.root.flow().count())
        assertEquals(game.root.sgf(), roundTrip.root.sgf())
    }
}
