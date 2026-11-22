package cn.izis.izisbridge

import org.junit.Assert.*
import org.junit.Test

class PhysicalPositionTest {
    @Test fun confirmationStabilityAndReconnect() {
        val state = PhysicalPosition()
        val empty = IntArray(361)
        state.accept(empty, "game:1")
        state.observe(empty, 0); state.observe(empty, 600)
        assertTrue(state.ready(600))
        val placed = empty.copyOf().apply { this[BoardPosition.fullPoint(0, 9)] = 1 }
        state.observe(placed, 700)
        assertNull(state.proposal(1, 9, 1299))
        assertEquals(0, state.proposal(1, 9, 1300))
        assertNull(state.proposal(2, 9, 1300))
        assertArrayEquals(empty, state.accepted)
        state.submitted(); assertNull(state.proposal(1, 9, 1300))
        state.reset(); state.observe(placed, 2000)
        assertNull(state.proposal(1, 9, 2600))
    }
    @Test fun quickReplyAfterPlayingTheOpponentStone() {
        val state = PhysicalPosition()
        val e6 = BoardPosition.fullPoint(5 * 9 + 4, 9)
        val g4 = BoardPosition.fullPoint(3 * 9 + 6, 9)
        val f4 = BoardPosition.fullPoint(3 * 9 + 5, 9)
        val f5 = 4 * 9 + 5
        val before = IntArray(361).apply { this[e6] = 1; this[g4] = 2 }
        state.accept(before, "game:2")
        state.observe(before, 0)
        state.observe(before, 700)
        val after = before.copyOf().apply { this[f4] = 1 }
        state.accept(after, "game:3", opponentPoint = f4)

        // The next sensor frame already contains the AI stone and the human reply.
        val reply = after.copyOf().apply { this[BoardPosition.fullPoint(f5, 9)] = 2 }
        state.observe(reply, 800)
        assertNull(state.proposal(2, 9, 1399, allowRemoved = true))
        assertEquals(f5, state.proposal(2, 9, 1400, allowRemoved = true))
        assertEquals("Checking your move…", state.guidance(9, replyColor = 2))

        state.observe(reply.copyOf().apply { this[f4] = 0 }, 1500)
        assertNull(state.proposal(2, 9, 2100, allowRemoved = true))
        state.reset()
        state.observe(reply, 2200)
        assertNull(state.proposal(2, 9, 2800, allowRemoved = true))
        assertTrue(state.guidance(9, replyColor = 2).contains("Lift the stone at F5"))
    }

    @Test fun outsideStoneAndMultipleChangesCannotPropose() {
        val state = PhysicalPosition(); val empty = IntArray(361)
        state.accept(empty, "1"); state.observe(empty, 0); state.observe(empty, 600)
        val board = empty.copyOf().apply { this[0] = 1 }
        state.observe(board, 700); assertNull(state.proposal(1, 9, 1400))
        board[BoardPosition.fullPoint(0, 9)] = 1
        state.observe(board, 1500); assertNull(state.proposal(1, 9, 2200))
    }
    @Test fun displacedStonesRemainCorrectionsUntilRestored() {
        for (color in 1..2) {
            val state = PhysicalPosition()
            val accepted = IntArray(361).apply { this[60] = color }
            state.accept(accepted, "1"); state.observe(accepted, 0); state.observe(accepted, 600)
            val displaced = IntArray(361).apply { this[72] = color }
            state.observe(displaced, 700); state.observe(displaced, 1300)
            assertNull(state.proposal(color, 19, 1300))
            assertEquals(mapOf(60 to color), state.corrections(19))
            assertArrayEquals(accepted, state.accepted)
            state.observe(accepted, 1400)
            assertEquals(mapOf(60 to color), state.corrections(19))
            assertFalse(state.ready(1400))
            state.observe(accepted, 2000); assertTrue(state.ready(2000))
            assertTrue(state.corrections(19).isEmpty())
        }
    }
    @Test fun wrongColorAndCapturedStonesHaveScreenGuidance() {
        val state = PhysicalPosition()
        state.accept(IntArray(361).apply { this[60] = 1; this[72] = 2 }, "1")
        state.observe(IntArray(361).apply { this[60] = 2; this[72] = 2 }, 0)
        assertTrue(state.guidance(19).contains("Replace stone at D4 with black"))
        assertEquals(mapOf(60 to 1), state.corrections(19))
        state.accept(IntArray(361).apply { this[60] = 2 }, "capture:2")
        assertTrue(state.guidance(19).contains("Remove extra stone at Q4"))
        assertTrue(state.corrections(19).isEmpty())
        assertTrue(state.differs())
    }
}
