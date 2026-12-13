package cn.izis.izisbridge

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PerformanceTest {
    @Test fun upstreamReportAndBranches() {
        val game = StudyGame(readSgf("(;SZ[9];B[bh];W[cg](;B[ai])(;B[bg]))").single())
        val line = game.main().toList()
        val data = line.zip(listOf(0, -4, -3, -3)).associate { (node, score) ->
            val delta = if (node.path().size % 2 == 0) 1 else -1
            node to StudyEvaluation("test", JSONObject("""{"rootInfo":{"scoreLead":$score},"moveInfos":[
                {"move":"A1","order":0,"prior":0.6,"scoreLead":$score},
                {"move":"B2","order":1,"prior":0.4,"scoreLead":${score - delta}}]}"""))
        }
        val report = reviewedMoves(game, line, data)
        assertEquals(43.9574186575, accuracy(report.filter { it.move.color == 1 })!!, 1e-7)
        assertEquals(75.0, accuracy(listOf(report[1]))!!, 1e-7)
        assertEquals(listOf(false, false, true), report.map { it.approved })
        assertEquals(listOf(true, false, true), report.map { it.topFive })
        assertEquals(3.0, report.first().realized!!, 0.0)
        assertEquals(2, reviewedMoves(game, line.dropLast(1) + line[2].children.last(), data).size)
        assertEquals(1, reviewedMoves(game, line, data + (line[1] to data.getValue(line[1]).copy(engine = "other"))).size)
    }
}
