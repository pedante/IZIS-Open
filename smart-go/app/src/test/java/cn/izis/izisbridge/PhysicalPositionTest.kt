package cn.izis.izisbridge

import org.junit.Assert.*
import org.junit.Test

class PhysicalPositionTest {
    @Test fun placingAndTakingAPrisonerInOneFrameDoesNotAskForRestoration() {
        val state = PhysicalPosition()
        val before = IntArray(361).apply { this[0] = 2; this[19] = 1 }
        state.accept(before, "capture:1")
        state.observe(before, 0)
        state.observe(before, 600)
        state.observe(before.copyOf().apply { this[1] = 1; this[0] = 0 }, 700)
        val point = state.provisionalPoint(1, 19)!!
        val move = state.preview(point, 1, 19) { boardAfterMove(19, before, point, 1) }!!
        assertEquals(setOf(0), move.prisoners)
        assertEquals(listOf(BoardInstruction(R.string.checking_your_move)), state.guidance(19, replyColor = 1, move = move))
        assertTrue(state.corrections(19, move.prisoners).isEmpty())
        assertNull(state.proposal(1, 19, 700, allowRemoved = true))
        assertEquals(1, state.proposal(1, 19, 1300, allowRemoved = true))
    }

    @Test fun captureRemovalsCanContinueInAnyOrderDuringVerification() {
        val before = IntArray(361).apply {
            this[0] = 2; this[1] = 2
            this[19] = 1; this[20] = 1; this[30] = 2
        }
        val after = boardAfterMove(19, before, 2, 1)
        for (order in listOf(listOf(0, 1), listOf(1, 0))) {
            val state = PhysicalPosition()
            state.accept(before, "capture:1")
            state.observe(before, 0); state.observe(before, 600)
            val physical = before.copyOf().apply { this[2] = 1 }
            state.observe(physical, 700)
            assertEquals(2, state.proposal(1, 19, 1300))
            state.submitted(2, 19)
            order.forEachIndexed { index, prisoner ->
                physical[prisoner] = 0
                state.observe(physical, 1400L + index * 100)
                val pending = state.preview(2, 1, 19) { after }!!
                assertEquals(setOf(0, 1), pending.prisoners)
                assertTrue(state.corrections(19, pending.prisoners).isEmpty())
                assertTrue(state.matchesMove(1, 19, 2, pending.prisoners))
            }
            assertNull(state.proposal(1, 19, 2500, correction = true, allowRemoved = true))
            // A rejected move returns to the original target even if the request ran slowly.
            assertTrue(state.guidance(19).contains(BoardInstruction(R.string.restore_stone, "A1", 2)))
            physical[30] = 0
            state.observe(physical, 2600)
            val pending = state.preview(2, 1, 19) { after }!!
            assertFalse(state.matchesMove(1, 19, 2, pending.prisoners))
            assertEquals(mapOf(30 to 2), state.corrections(19, pending.prisoners))
            assertEquals(listOf(BoardInstruction(R.string.restore_stone, "M2", 2)), state.guidance(19, move = pending))
            state.reset()
            physical[30] = 2
            state.observe(physical, 2800)
            assertNull(state.proposal(1, 19, 3500, allowRemoved = true))
            assertTrue(state.guidance(19).contains(BoardInstruction(R.string.restore_stone, "A1", 2)))
            state.accept(after, "capture:2")
            state.observe(physical, 3500)
            assertTrue(state.ready(3500))
        }
    }

    @Test fun acceptedCaptureCanWaitForDelayedPrisonerRemoval() {
        val before = IntArray(361).apply { this[0] = 2; this[19] = 1 }
        val state = PhysicalPosition()
        state.accept(before, "capture:1")
        val placed = before.copyOf().apply { this[1] = 1 }
        state.observe(placed, 0)
        state.accept(boardAfterMove(19, before, 1, 1), "capture:2")
        assertEquals(listOf(BoardInstruction(R.string.extra_stone, "A1")), state.guidance(19))
        assertTrue(state.corrections(19).isEmpty())
        state.observe(placed.apply { this[0] = 0 }, 900)
        state.observe(placed, 1500)
        assertTrue(state.ready(1500))
    }

    @Test fun immediateReplyCanCaptureAsSoonAsTheOpponentStoneIsObserved() {
        val state = PhysicalPosition()
        val before = IntArray(361).apply { this[0] = 2; this[19] = 1 }
        state.accept(before, "capture:1")
        state.observe(before, 0); state.observe(before, 600)
        val opponent = before.copyOf().apply { this[30] = 2 }
        state.accept(opponent, "capture:2", opponentPoint = 30)
        val placed = opponent.copyOf().apply { this[1] = 1; this[0] = 0 }
        state.observe(placed.copyOf().apply { this[30] = 0 }, 700)
        assertNull(state.provisionalPoint(1, 19))
        state.observe(placed, 800)
        val point = state.provisionalPoint(1, 19)!!
        val move = state.preview(point, 1, 19) { boardAfterMove(19, opponent, point, 1) }!!
        assertEquals(1, state.proposal(1, 19, 1400, prisoners = move.prisoners))
    }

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
        assertEquals(listOf(BoardInstruction(R.string.checking_your_move)), state.guidance(9, replyColor = 2))

        state.observe(reply.copyOf().apply { this[f4] = 0 }, 1500)
        assertNull(state.proposal(2, 9, 2100, allowRemoved = true))
        state.reset()
        state.observe(reply, 2200)
        assertNull(state.proposal(2, 9, 2800, allowRemoved = true))
        assertTrue(state.guidance(9, replyColor = 2).contains(BoardInstruction(R.string.lift_stone, "F5")))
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
        assertTrue(state.guidance(19).contains(BoardInstruction(R.string.replace_stone_at_with, "D4", 1)))
        assertEquals(mapOf(60 to 1), state.corrections(19))
        state.accept(IntArray(361).apply { this[60] = 2 }, "capture:2")
        assertTrue(state.guidance(19).contains(BoardInstruction(R.string.extra_stone, "Q4")))
        assertTrue(state.corrections(19).isEmpty())
        assertTrue(state.differs())
    }
}
