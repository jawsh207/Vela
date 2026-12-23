/** Checks that empty pages go, that the others keep their ids, and where a carried widget lands. */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmptyPagesTest {

    private fun app(id: String, page: Int, col: Int = 0, row: Int = 0) =
        HomeItem(id = id, kind = HomeItemKind.APP, col = col, row = row, page = page)

    @Test
    fun anEmptyPageGoesAndTheOthersCloseUp() {
        val tidy = withoutEmptyPages(listOf(app("a", 0), app("b", 2), app("c", 4)), listOf(0, 1, 2, 3, 4))
        assertEquals(listOf(0, 1, 2), tidy.items.map { it.page })
        assertEquals("each page keeps its own id", listOf(0, 2, 4), tidy.ids)
    }

    @Test
    fun theFirstPageGoesToo() {
        val tidy = withoutEmptyPages(listOf(app("a", 1)), listOf(0, 1))
        assertEquals(0, tidy.items.single().page)
        assertEquals(listOf(1), tidy.ids)
    }

    @Test
    fun anEmptyDesktopKeepsOnePage() {
        assertEquals(listOf(3), withoutEmptyPages(emptyList(), listOf(3, 4)).ids)
        assertEquals(listOf(0), withoutEmptyPages(emptyList(), emptyList()).ids)
    }

    @Test
    fun aNewPageGetsTheIdItWasShownWith() {
        val before = LayoutData(homeItems = listOf(app("a", 0), app("b", 1)), pageIds = listOf(0, 1))
        val shown = before.pageId(2)
        // "b", alone on the second page, is dropped on the new third one.
        val tidy = withoutEmptyPages(listOf(app("a", 0), app("b", 2)), before.pageIds)
        assertEquals(listOf(0, shown), tidy.ids)
        assertEquals(listOf(0, 1), tidy.items.map { it.page })
    }

    @Test
    fun idsAreNeverTheSame() {
        assertEquals(listOf(5, 2, 6), pageIdsFor(listOf(5, 5, 2), 3))
    }

    @Test
    fun aWidgetLandsWhereItIsHeldOrNextToIt() {
        val items = listOf(app("a", 0, col = 1, row = 1), app("elsewhere", 1))
        assertEquals(2 to 2, nearestFreeCell(items, 2, 2, 2, 2, 4, 4, page = 0))
        assertEquals(2 to 1, nearestFreeCell(items, 1, 1, 2, 2, 4, 4, page = 0))
        assertEquals(1 to 1, nearestFreeCell(items, 1, 1, 2, 2, 4, 4, page = 1))
    }

    @Test
    fun aMovedWidgetTakesTheNearestSpaceAndAnIconTheOneItIsOn() {
        val widget = HomeItem("w", HomeItemKind.WIDGET, col = 0, row = 0, page = 1, spanCols = 2, spanRows = 1)
        val others = listOf(widget, app("a", 1, col = 2, row = 2))
        assertEquals("its own place is free to it", 1 to 0, landingCell(widget, others, 1, 0, 4, 4))
        assertEquals("next to the icon", 2 to 1, landingCell(widget, others, 2, 2, 4, 4))
        assertEquals("onto it, to make a folder", 2 to 2, landingCell(app("b", 1), others, 2, 2, 4, 4))
        assertNull(landingCell(widget, listOf(app("a", 0), app("b", 0, col = 1)), 0, 0, 2, 1))
    }

    @Test
    fun aFullPageHasNoRoom() {
        val items = listOf(app("a", 0), app("b", 0, col = 1))
        assertNull(nearestFreeCell(items, 0, 0, 1, 1, 2, 1, page = 0))
        assertNull(nearestFreeCell(emptyList(), 0, 0, 3, 1, 2, 2, page = 0))
    }
}
