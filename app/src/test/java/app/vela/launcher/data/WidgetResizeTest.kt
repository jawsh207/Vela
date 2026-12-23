/** Checks how far a widget's sides can be dragged. */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetResizeTest {

    private val widget = HomeItem(id = "w", kind = HomeItemKind.WIDGET, col = 1, row = 1, spanCols = 2, spanRows = 2)

    private fun app(id: String, col: Int, row: Int, page: Int = 0) =
        HomeItem(id = id, kind = HomeItemKind.APP, col = col, row = row, page = page)

    private fun drag(edge: ResizeEdge, cells: Int, vararg others: HomeItem) =
        resizedBlock(listOf(widget) + others, widget, edge, cells, columns = 5, rows = 5)

    @Test
    fun eachSideMovesOnItsOwn() {
        assertEquals(CellBlock(1, 1, 3, 2), drag(ResizeEdge.RIGHT, 1))
        assertEquals(CellBlock(0, 1, 3, 2), drag(ResizeEdge.LEFT, -1))
        assertEquals(CellBlock(2, 1, 1, 2), drag(ResizeEdge.LEFT, 1))
        assertEquals(CellBlock(1, 0, 2, 3), drag(ResizeEdge.TOP, -1))
        assertEquals(CellBlock(1, 1, 2, 1), drag(ResizeEdge.BOTTOM, -1))
    }

    @Test
    fun itStopsAtTheGridAndAtOneCell() {
        assertEquals(CellBlock(1, 1, 4, 2), drag(ResizeEdge.RIGHT, 9))
        assertEquals(CellBlock(0, 1, 3, 2), drag(ResizeEdge.LEFT, -9))
        assertEquals(CellBlock(1, 1, 1, 2), drag(ResizeEdge.RIGHT, -9))
        assertEquals(CellBlock(1, 2, 2, 1), drag(ResizeEdge.TOP, 9))
    }

    @Test
    fun itStopsAtAnotherItemButNotOneOnAnotherPage() {
        assertEquals(CellBlock(1, 1, 3, 2), drag(ResizeEdge.RIGHT, 2, app("a", col = 4, row = 2)))
        assertEquals(CellBlock(1, 1, 4, 2), drag(ResizeEdge.RIGHT, 2, app("a", col = 4, row = 2, page = 1)))
    }

    @Test
    fun aBlockMustBeFreeAndOnTheGrid() {
        val items = listOf(widget, app("a", col = 4, row = 4))
        assertTrue(fitsBlock(items, widget, CellBlock(0, 0, 4, 5), 5, 5))
        assertFalse(fitsBlock(items, widget, CellBlock(0, 0, 5, 5), 5, 5))
        assertFalse(fitsBlock(items, widget, CellBlock(4, 0, 2, 1), 5, 5))
        assertFalse(fitsBlock(items, widget, CellBlock(0, 0, 0, 1), 5, 5))
    }
}
