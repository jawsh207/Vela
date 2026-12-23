/** Checks when dragging past the last page makes a new one. */
package app.vela.launcher.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewPageTest {

    private fun app(id: String, page: Int) = HomeItem(id = id, kind = HomeItemKind.APP, col = 0, row = 0, page = page)

    @Test
    fun aPageIsAddedAfterOneWithSomethingOnIt() {
        assertTrue(canAddPageFor(listOf(app("a", 0)), pages = 1, draggedId = null))
        assertTrue(canAddPageFor(listOf(app("a", 1), app("b", 0)), pages = 2, draggedId = "b"))
    }

    @Test
    fun anEmptyLastPageIsEnough() {
        assertFalse(canAddPageFor(listOf(app("a", 0)), pages = 2, draggedId = null))
        assertFalse("only the dragged tile is there", canAddPageFor(listOf(app("a", 0)), pages = 1, draggedId = "a"))
        assertFalse(canAddPageFor(emptyList(), pages = 1, draggedId = null))
    }

    @Test
    fun thereIsAMost() {
        assertFalse(canAddPageFor(listOf(app("a", MaxHomePages - 1)), pages = MaxHomePages, draggedId = null))
    }
}
