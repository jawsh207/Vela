/** Checks that a full folder refuses another app instead of losing it, and when a name is one's own. */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderLimitTest {

    private fun apps(count: Int) = (1..count).map { "p$it/a" }

    private fun app(id: String, key: String, col: Int) =
        HomeItem(id = id, kind = HomeItemKind.APP, col = col, row = 0, appKey = key)

    private fun folder(id: String, count: Int, col: Int = 0) =
        HomeItem(id = id, kind = HomeItemKind.FOLDER, col = col, row = 0, folder = HomeFolder("F", apps(count)))

    @Test
    fun aFullFolderRefusesAnotherApp() {
        val items = listOf(folder("f", MaxFolderApps), app("x", "new/a", 1))
        assertEquals(items, resolveHomeDrop(items, "x", 0, 0, 4, 4))
        assertTrue(overfillsFolder(items, "x", 0, 0, page = 0))
    }

    @Test
    fun theLastPlaceCanBeFilled() {
        val items = listOf(folder("f", MaxFolderApps - 1), app("x", "new/a", 1))
        val folder = resolveHomeDrop(items, "x", 0, 0, 4, 4).single().folder
        assertEquals(MaxFolderApps, folder?.appKeys?.size)
        assertFalse(overfillsFolder(items, "x", 0, 0, page = 0))
    }

    @Test
    fun anAppAlreadyInAFullFolderStillFoldsIn() {
        val items = listOf(folder("f", MaxFolderApps), app("x", "p1/a", 1))
        assertEquals(listOf("f"), resolveHomeDrop(items, "x", 0, 0, 4, 4).map { it.id })
    }

    @Test
    fun theSameAppTwiceMakesNoFolder() {
        val items = listOf(app("x", "p/a", 0), app("y", "p/a", 1))
        assertEquals(items, resolveHomeDrop(items, "y", 0, 0, 4, 4))
    }

    @Test
    fun aFullDockFolderRefusesAnotherApp() {
        val slots = listOf(DockSlot("x", appKey = "new/a"), DockSlot("f", folder = HomeFolder("F", apps(MaxFolderApps))))
        assertEquals(slots, dockFold(slots, "x", "f"))
    }

    @Test
    fun aNameIsKeptUnlessItIsTheAppsOwn() {
        assertEquals("Mail", customLabel(" Mail ", ownLabel = "Gmail"))
        assertEquals("only the capitals differ", "gmail", customLabel("gmail", ownLabel = "Gmail"))
        assertNull(customLabel("Gmail", ownLabel = "Gmail"))
        assertNull(customLabel("  ", ownLabel = "Gmail"))
    }
}
