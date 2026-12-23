/** Checks that the dock's icons line up with the desktop's outer columns and never overlap. */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockPlacesTest {

    private val width = 379f
    private val gap = 6f

    private fun column(columns: Int) = (width - gap * (columns - 1)) / columns

    private fun places(count: Int, columns: Int, closest: Float = 50f) =
        DockPlaces(width, count, columns, gap, closest)

    @Test
    fun aDockAsWideAsTheGridSitsUnderEveryColumn() {
        val dock = places(count = 5, columns = 5)
        for (place in 0 until 5) {
            assertEquals(column(5) / 2 + place * (column(5) + gap), dock.center(place), 0.01f)
        }
    }

    @Test
    fun theSidesMatchTheDesktopWithFewerOrMoreIcons() {
        for (count in 2..6) {
            val dock = places(count, columns = 5)
            assertEquals("$count icons", column(5) / 2, dock.center(0), 0.01f)
            assertEquals("$count icons", width - column(5) / 2, dock.center(count - 1), 0.01f)
        }
    }

    @Test
    fun oneIconSitsInTheMiddle() {
        assertEquals(width / 2, places(count = 1, columns = 5).center(0), 0.01f)
    }

    @Test
    fun aCrowdedDockUsesTheSidesRatherThanOverlap() {
        val dock = places(count = 8, columns = 3, closest = 45f)
        assertTrue(dock.step >= 45f)
        assertTrue(dock.inset < column(3) / 2)
        assertEquals(width - dock.inset, dock.center(7), 0.01f)
    }

    @Test
    fun dropsLandOnTheNearestPlace() {
        for (count in 1..8) {
            val dock = places(count, columns = 5)
            for (place in 0 until count) {
                assertEquals(place, dock.placeAt(dock.center(place)))
                assertEquals(place, dock.insertAt(dock.center(place) - 5f))
                assertEquals(place + 1, dock.insertAt(dock.center(place) + 5f))
            }
        }
    }
}
