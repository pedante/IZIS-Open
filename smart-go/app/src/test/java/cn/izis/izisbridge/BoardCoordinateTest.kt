package cn.izis.izisbridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoardCoordinateTest {
    @Test fun keyboardCoordinatesFollowBoardOrientation() {
        assertEquals(0, selectedIntersection("a1", 9))
        assertEquals(40, selectedIntersection(" E5 ", 9))
        assertEquals(80, selectedIntersection("J9", 9))
        assertEquals(624, selectedIntersection("Z25", 25))
        for (invalid in listOf("I1", "K1", "A10", "E0", "")) assertNull(selectedIntersection(invalid, 9))
    }
}
