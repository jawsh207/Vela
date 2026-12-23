/** Checks where an app dragged from the drawer onto the dock lands, and when it can't. */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DockDropTest {

    private val folder = DockSlot("f", folder = HomeFolder("Work", listOf("a/a", "b/b"), smart = true))
    private val dock = listOf(dockAppSlot("m/m"), folder)

    private fun drop(spot: DockSpot, app: String = "new/a", slots: List<DockSlot> = dock, places: Int = 5) =
        dropAppOnDock(slots, app, spot, places)

    @Test
    fun intoAFolderWhichKeepsItsNameAndCover() {
        val (slots, result) = drop(DockSpot("f", 1))
        assertEquals(DropResult.Landed, result)
        assertEquals(listOf(dock[0], folder.copy(folder = folder.folder?.copy(appKeys = listOf("a/a", "b/b", "new/a")))), slots)
    }

    @Test
    fun ontoAnAppMakesAFolder() {
        val (slots, result) = drop(DockSpot(dock[0].id, 0))
        assertEquals(DropResult.Landed, result)
        assertEquals(listOf("m/m", "new/a"), slots[0].folder?.appKeys)
        assertEquals(2, slots.size)
    }

    @Test
    fun intoAGapTakesAPlaceOfItsOwn() {
        assertEquals(listOf("m/m", "new/a", null), drop(DockSpot(null, 1)).first.map { it.appKey })
        assertEquals("new/a", drop(DockSpot(null, 9)).first.last().appKey)
    }

    @Test
    fun aFullDockStillTakesAppsIntoFolders() {
        assertEquals(dock to DropResult.NoRoom, drop(DockSpot(null, 1), places = 2))
        assertEquals(DropResult.Landed, drop(DockSpot("f", 1), places = 2).second)
    }

    @Test
    fun aFullFolderAndAnAppAlreadyThereAreRefused() {
        val full = listOf(DockSlot("f", folder = HomeFolder("F", (1..MaxFolderApps).map { "p$it/a" })))
        assertEquals(full to DropResult.NoRoom, drop(DockSpot("f", 0), slots = full))
        assertEquals(dock to DropResult.AlreadyInDock, drop(DockSpot("f", 1), app = "m/m"))
        assertEquals(dock to DropResult.AlreadyInDock, drop(DockSpot(null, 0), app = "a/a"))
    }

    @Test
    fun anAppBackFromTheFolderMadeOfItGetsAnotherId() {
        val made = listOf(DockSlot("app:new/a", folder = HomeFolder("F", listOf("x/x"))))
        assertEquals(2, drop(DockSpot(null, 1), slots = made).first.distinctBy { it.id }.size)
        assertEquals(listOf("x/x", "new/a"), drop(DockSpot("app:new/a", 0), slots = made).first.single().folder?.appKeys)
    }

    @Test
    fun aFolderThatIsGoneMeanwhileTakesNothing() = assertEquals(dock to DropResult.NoRoom, drop(DockSpot("gone", 0)))
}
