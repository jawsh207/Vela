/** Checks where a long-press menu opens, and that its actions stay in view under many shortcuts. */
package app.vela.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PopupPlaceTest {

    @Test
    fun opensAboveTheFingerWhenThereIsRoom() {
        assertEquals(256, popupTop(finger = 600, height = 300, top = 40, bottom = 800, gap = 44))
    }

    @Test
    fun opensBelowTheFingerOtherwise() {
        assertEquals(244, popupTop(finger = 200, height = 300, top = 40, bottom = 800, gap = 44))
    }

    @Test
    fun neverReachesUnderTheNavigationBar() {
        val top = popupTop(finger = 450, height = 500, top = 40, bottom = 800, gap = 44)
        assertEquals(800, top + 500)
    }

    @Test
    fun startsAtTheTopWhenItFillsTheScreen() {
        assertEquals(40, popupTop(finger = 300, height = 760, top = 40, bottom = 800, gap = 44))
    }

    @Test
    fun everythingShowsWhenItFits() {
        assertEquals(100, heightAboveActions(above = 100, actions = 330, room = 520, peek = 86))
    }

    @Test
    fun shortcutsGiveWayToTheActions() {
        assertEquals(190, heightAboveActions(above = 268, actions = 330, room = 520, peek = 86))
    }

    @Test
    fun someShortcutsAlwaysShow() {
        assertEquals(86, heightAboveActions(above = 268, actions = 330, room = 340, peek = 86))
        assertEquals("no more than there is", 8, heightAboveActions(above = 8, actions = 330, room = 300, peek = 86))
    }
}
