/** Checks that icons get the sizes Loom gives them on the same screen and grid. */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IconSizingTest {

    // A 411 x 914 dp phone, less its bars: on its side it has the least width.
    private val pixel = ScreenRoom(widthDp = 363f, heightDp = 838f, shortSideDp = 411f)

    @Test
    fun aRecentPhoneGetsThePlatformsLargeIcons() {
        assertEquals(66 * 0.92f, IconSizing.homeDp(pixel, columns = 4, dock = 4), 0.2f)
        assertEquals(66 * 0.92f, IconSizing.drawerDp(pixel, columns = 4), 0.2f)
    }

    @Test
    fun moreColumnsThanTheScreensOwnGridShrinkIcons() {
        assertEquals(411 / 5f * 0.78f * 0.92f, IconSizing.homeDp(pixel, columns = 5, dock = 5), 0.01f)
        assertEquals((411 - 32) / 6f * 0.78f * 0.92f, IconSizing.drawerDp(pixel, columns = 6), 0.01f)
    }

    @Test
    fun aFullerDockShrinksThemToo() {
        assertEquals(
            IconSizing.homeDp(pixel, columns = 7, dock = 7),
            IconSizing.homeDp(pixel, columns = 4, dock = 7),
            0f,
        )
    }

    @Test
    fun aScreenInTheTableGetsItsOwnSize() {
        val room = ScreenRoom(406f, 694f, 406f)
        assertEquals(56 * 0.92f, IconSizing.homeDp(room, columns = 5, dock = 5), 0.01f)
    }

    @Test
    fun iconsAlwaysFitTheirColumn() {
        for (short in 320..599 step 9) for (columns in GridConfig.Columns) {
            val room = ScreenRoom(short - 48f, short * 2f, short.toFloat())
            val cell = (short - 32f - 6f * (columns - 1)) / columns
            val icon = IconSizing.homeDp(room, columns, columns)
            assertTrue("$icon in $cell, $short dp, $columns columns", icon <= cell)
        }
    }

    @Test
    fun aShortCellLeavesRoomForTheName() {
        assertEquals(60f, IconSizing.inCell(60f, cellDp = 120f, labelDp = 22f), 0f)
        assertEquals(42f, IconSizing.inCell(60f, cellDp = 64f, labelDp = 22f), 0f)
        assertEquals(24f, IconSizing.inCell(60f, cellDp = 30f, labelDp = 22f), 0f)
    }
}
