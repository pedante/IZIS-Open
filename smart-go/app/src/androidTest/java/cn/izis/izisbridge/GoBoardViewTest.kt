package cn.izis.izisbridge

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.matcher.ViewMatchers.withHint
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GoBoardViewTest {
    @Test fun accessibilityClickOpensAKeyboardCoordinatePicker() {
        var selected = -1
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.onActivity { activity ->
                val board = GoBoardView(activity).apply { size = 9; onPoint = { selected = it } }
                activity.setContentView(board)
                assertTrue(board.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null))
            }
            onView(withHint("Coordinate, e.g. A1")).perform(replaceText("E5"))
            onView(withText("Select")).perform(click())
            org.junit.Assert.assertEquals(40, selected)
        }
    }

    @Test fun reviewCandidateMarkersRenderDistinctColorsAroundTheirRanks() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = GoBoardView(instrumentation.targetContext).apply {
                size = 9
                expected = IntArray(81)
                dots = listOf(BoardDot(40, 0xff176342.toInt(), 1), BoardDot(39, 0xff254f77.toInt(), 2))
                layout(0, 0, 200, 200)
            }
            val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val first = bitmap.getPixel(106, 105)
            val second = bitmap.getPixel(84, 105)
            assertTrue(Color.green(first) > Color.blue(first))
            assertTrue(Color.blue(second) > Color.green(second))
        }
    }

    @Test fun extraStoneIsFadedButStillMarkedForRemoval() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = GoBoardView(instrumentation.targetContext).apply {
                size = 9; expected = IntArray(81)
                physical = IntArray(81).apply { this[40] = 1 }
                layout(0, 0, 200, 200)
            }
            val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            view.draw(canvas)
            assertTrue(Color.red(bitmap.getPixel(104, 104)) in 95..190)
            val ring = bitmap.getPixel(110, 100)
            assertTrue(Color.red(ring) > Color.green(ring) + 50)
        }
    }

    @Test fun missingSnapshotKeepsAcceptedStonesSolid() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = GoBoardView(instrumentation.targetContext)
            view.size = 9
            view.expected = IntArray(81).apply { this[40] = 1 }
            view.layout(0, 0, 200, 200)
            val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            view.draw(canvas)
            val solid = bitmap.getPixel(104, 104)
            assertTrue(Color.red(solid) < 75)

            view.physical = IntArray(81)
            view.draw(canvas)
            assertNotEquals(solid, bitmap.getPixel(104, 104))
        }
    }
}
