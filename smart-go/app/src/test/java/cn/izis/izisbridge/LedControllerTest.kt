package cn.izis.izisbridge

import org.junit.Assert.*
import org.junit.Test

class LedControllerTest {
    @Test fun mixedRecommendationTiersFitOneAcknowledgedBatch() {
        for (level in listOf(3, 6, 8)) {
            val points = listOf(0x000800, JosekiPreference.GOOD.ledRgb, JosekiPreference.IDEAL.ledRgb, 0x000008)
                .mapIndexed { i, rgb -> i + 1 to LedController.color(rgb, level) }.toMap()
            assertTrue(LedController.allowed(LedController.batch(points)))
            assertNotEquals(points[1], points[3])
            assertNotEquals(points[2], points[4])
        }
    }

    @Test fun changingReviewSuggestionsClearsTheOldPatternAndRestoresTurn() {
        val sent = mutableListOf<String>()
        val leds = LedController({ assertTrue(LedController.allowed(it)); sent.add(it) }, {})
        val options = mapOf(181 to LedController.GREEN)
        leds.display(options, turn = 1, review = true)
        leds.tick(0)
        leds.receive("~LOS#")
        leds.tick(1)
        leds.display(emptyMap(), turn = 2, review = true)
        leds.receive("~HSM#")
        leds.tick(2)
        leds.receive("~ALC#")
        leds.tick(3)
        leds.receive("~LOS#")
        assertEquals(listOf("~LED11#", LedController.batch(options), "~RGC#", "~LED21#"), sent)
        leds.cleanup()
        leds.tick(4)
        leds.receive("~ALC#")
        leds.tick(5)
        assertFalse(leds.clean())
        leds.receive("~LOS#")
        assertTrue(leds.clean())
        assertEquals(listOf("~RGC#", "~LED10#"), sent.takeLast(2))
    }

    @Test fun studyRecoversOnlyFromRecognizedCompactSnapshotSizes() {
        for (size in listOf(81, 169, 225)) assertTrue(BoardPosition.isCompactSnapshot("~SDA${"0".repeat(size)}#"))
        assertFalse(BoardPosition.isCompactSnapshot("~SDA${"0".repeat(361)}#"))
        assertFalse(BoardPosition.isCompactSnapshot("~SDA${"0".repeat(80)}3#"))
        assertTrue(LedController.allowed("~BOD19#"))
        assertFalse(LedController.allowed("~BOD09#"))
    }

    @Test fun openingStudyClearsThePreviousFrameBeforeShowingNewOptions() {
        val sent = mutableListOf<String>()
        val leds = LedController({ assertTrue(LedController.allowed(it)); sent.add(it) }, {})
        val boundary = mapOf(81 to LedController.GREEN)
        val options = mapOf(181 to LedController.GREEN, 182 to "r000g000b008")
        leds.display(boundary)
        leds.tick(0)
        leds.clearDisplay()
        leds.display(options)
        leds.tick(1)
        assertEquals(listOf(LedController.batch(boundary)), sent)
        leds.receive("~HSM#")
        leds.tick(2)
        assertEquals("~RGC#", sent.last())
        leds.receive("~HSM#")
        leds.tick(3)
        assertEquals(2, sent.size)
        leds.receive("~ALC#")
        leds.tick(4)
        assertEquals(listOf(LedController.batch(boundary), "~RGC#", LedController.batch(options)), sent)
    }

    @Test fun stoneGuidanceUsesGreenForBlackAndWhiteForWhite() {
        for ((color, rgb) in listOf(1 to LedController.GREEN, 2 to LedController.WHITE)) {
            val sent = mutableListOf<String>()
            val leds = LedController({ assertTrue(LedController.allowed(it)); sent.add(it) }, {})
            leds.display(mapOf(181 to LedController.color(stoneLedRgb(color), 8)))
            leds.tick(0, IntArray(361))
            assertEquals(listOf(LedController.batch(mapOf(181 to rgb))), sent)
        }
    }

    @Test fun removalCorrectionLightsAnOccupiedPointAtEveryBrightness() {
        for (brightness in listOf(3, 6, 8)) {
            val sent = mutableListOf<String>()
            val leds = LedController({ command ->
                require(LedController.allowed(command)) { "Invalid board command" }
                sent.add(command)
            }, {})
            val board = IntArray(361).apply { this[180] = 1 }
            val red = LedController.color(0x080000, brightness)
            leds.display(emptyMap(), 181 to red, allowOccupied = true)
            leds.tick(0, board)
            assertEquals(listOf("~SHP181,$red,1#"), sent)
            leds.receive("~HCS#")

            board[180] = 0
            leds.display(emptyMap())
            leds.tick(1, board)
            assertEquals("~SHP181,${LedController.OFF},1#", sent.last())
            leds.receive("~HCS#")
            assertTrue(leds.clean())
        }
        assertFalse(LedController.allowed("~SHP181,r009g000b000,1#"))
    }

    @Test fun movesAndSuggestionRemovalLeaveFrameAlone() {
        for (size in listOf(9, 13, 19)) {
            val frame = BoardPosition.boundary(size).withIndex().filter { it.value }
                .associate { 361 - it.index to LedController.GREEN }
            val sent = mutableListOf<String>()
            val leds = LedController({ assertTrue(LedController.allowed(it)); sent.add(it) }, {})
            val board = IntArray(361)
            fun expect(command: String, ack: String) {
                sent.clear()
                leds.tick(1, board)
                leds.tick(2, board)
                assertEquals(listOf(command), sent)
                leds.receive(ack)
            }
            fun frameBatches() = frame.entries.chunked(4).forEach {
                expect(LedController.batch(it.associate { entry -> entry.toPair() }), "~HSM#")
            }
            leds.display(frame)
            frameBatches()
            for (point in 180..182) {
                leds.display(frame, point to LedController.WHITE)
                expect("~SHP${point},${LedController.WHITE},1#", "~HCS#")
                board[361 - point] = 1
                expect("~SHP${point},${LedController.OFF},1#", "~HCS#")
                sent.clear()
                leds.tick(3, board)
                assertTrue(sent.isEmpty())
            }
            val move = 183 to LedController.GREEN
            leds.display(frame, move)
            expect("~SHP183,${LedController.GREEN},1#", "~HCS#")
            val hints = mapOf(184 to LedController.RED, 185 to LedController.RED)
            leds.display(frame + hints, move)
            expect(LedController.batch(hints), "~HSM#")
            board[361 - 184] = 1
            leds.display(frame, move)
            expect("~SHP184,${LedController.OFF},1#", "~HCS#")
            expect("~SHP185,${LedController.OFF},1#", "~HCS#")
            expect("~SHP183,${LedController.GREEN},1#", "~HCS#")
            sent.clear()
            leds.tick(3, board)
            assertTrue(sent.isEmpty())
        }
    }

    @Test fun releaseRequiresAlcAndRetriesOnlyOnce() {
        val sent = mutableListOf<String>()
        val leds = LedController({ sent.add(it) }, {})
        leds.display(mapOf(181 to LedController.RED))
        leds.tick(0)
        leds.cleanup()
        leds.tick(1)
        leds.receive("~HSM#")
        assertFalse(leds.clean())
        leds.tick(3001)
        leds.tick(6001)
        leds.tick(9001)
        assertEquals(listOf("~RGC#", "~RGC#"), sent.drop(1))
        assertFalse(leds.clean())
        leds.cleanup()
        leds.tick(10000)
        leds.receive("~ALC#")
        assertTrue(leds.clean())
    }

    @Test fun switchingColoredOverlaysLeavesSmallBoardFramesAlone() {
        for (size in listOf(9, 13)) {
            val commands = mutableListOf<String>()
            val frame = BoardPosition.boundary(size).withIndex().filter { it.value }
                .associate { 361 - it.index to LedController.GREEN }
            val led = LedController({ assertTrue(LedController.allowed(it)); commands.add(it) }, {})
            fun render(pattern: Map<Int, String>): List<String> {
                commands.clear()
                led.display(frame + pattern)
                repeat(100) {
                    val before = commands.size
                    led.tick(it.toLong())
                    if (commands.size == before) return commands.toList()
                    led.receive("~HSM#")
                }
                error("LED updates did not settle")
            }
            val blue = LedController.color(0x000008, 8)
            val amber = LedController.color(0x040400, 8)
            render(mapOf(181 to blue))
            assertEquals(listOf(LedController.batch(mapOf(181 to LedController.OFF, 182 to amber))),
                render(mapOf(182 to amber)))
            assertEquals(listOf(LedController.batch(mapOf(182 to LedController.OFF))), render(emptyMap()))
        }
    }
}
