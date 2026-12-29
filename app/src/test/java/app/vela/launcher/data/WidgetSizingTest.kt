/** Checks how many cells a new widget takes on the home screen. */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetSizingTest {

    @Test
    fun aWidgetTakesTheCellsItsSizeNeeds() {
        assertEquals(1, cellsFor(sizeDp = 40f, cellDp = 70f, gapDp = 6f, most = 5))
        assertEquals("exactly one cell", 1, cellsFor(70f, 70f, 6f, 5))
        assertEquals("a little more than one", 2, cellsFor(71f, 70f, 6f, 5))
        assertEquals("two cells and the gap between them", 2, cellsFor(146f, 70f, 6f, 5))
        assertEquals("three", 3, cellsFor(180f, 70f, 6f, 5))
    }

    @Test
    fun neverLessThanOneCellNorMoreThanTheGrid() {
        assertEquals(1, cellsFor(0f, 70f, 6f, 5))
        assertEquals(5, cellsFor(2_000f, 70f, 6f, 5))
    }

    @Test
    fun theSizeTheAppAsksForInCellsCounts() {
        assertEquals(4 to 2, widgetCells(needs = 3 to 1, smallest = 2 to 1, target = 4 to 2, columns = 5, rows = 5))
    }

    @Test
    fun unlessItDoesNotAskOrTheGridCannot() {
        val needs = 3 to 2
        assertEquals("doesn't ask", needs, widgetCells(needs, 1 to 1, 0 to 0, columns = 5, rows = 5))
        assertEquals("too wide", needs, widgetCells(needs, 1 to 1, 5 to 2, columns = 4, rows = 5))
        assertEquals("smaller than it can be made", needs, widgetCells(needs, 2 to 2, 1 to 1, columns = 5, rows = 5))
    }
}
