/**
 * Checks the desktop's layout rules without a phone: moving onto a new grid keeps every item and
 * never stacks two in one cell, dock icons that no longer fit land on the desktop, and drops fold
 * apps into folders the way the home screen promises.
 */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {

    private fun app(id: String, col: Int, row: Int, page: Int = 0) = HomeItem(
        id = id,
        kind = HomeItemKind.APP,
        col = col,
        row = row,
        page = page,
        appKey = "pkg.$id/.Main",
    )

    private fun widget(id: String, col: Int, row: Int, w: Int, h: Int, page: Int = 0) = HomeItem(
        id = id,
        kind = HomeItemKind.WIDGET,
        col = col,
        row = row,
        page = page,
        appWidgetId = 7,
        spanCols = w,
        spanRows = h,
    )

    /** Every item inside the grid and no cell claimed twice. */
    private fun assertValid(items: List<HomeItem>, grid: GridConfig) {
        val taken = HashSet<Triple<Int, Int, Int>>()
        items.forEach { item ->
            assertTrue("${item.id} is outside the grid", item.col >= 0 && item.row >= 0)
            assertTrue("${item.id} is too wide", item.col + item.spanCols <= grid.columns)
            assertTrue("${item.id} is too tall", item.row + item.spanRows <= grid.rows)
            for (c in item.col until item.col + item.spanCols) {
                for (r in item.row until item.row + item.spanRows) {
                    assertTrue("${item.id} overlaps at $c,$r", taken.add(Triple(item.page, c, r)))
                }
            }
        }
    }

    @Test
    fun itemsThatStillFitKeepTheirCells() {
        val items = listOf(app("a", 0, 0), app("b", 2, 1), app("c", 1, 0, page = 1))
        val result = migrateLayout(items, GridConfig(columns = 4, rows = 4), pages = 2)
        assertEquals(items.toSet(), result.items.toSet())
        assertEquals(2, result.pages)
    }

    @Test
    fun itemsOffTheNewGridMoveToTheNearestFreeCell() {
        val items = listOf(app("a", 0, 0), app("far", 4, 4))
        val grid = GridConfig(columns = 3, rows = 3)
        val result = migrateLayout(items, grid)
        val far = result.items.single { it.id == "far" }
        // The nearest free cell to (4,4) on a 3x3 grid is its bottom-right corner.
        assertEquals(2 to 2, far.col to far.row)
        assertEquals(0, far.page)
        assertValid(result.items, grid)
    }

    @Test
    fun aFullPageSpillsOntoTheNextPageThenANewOne() {
        val grid = GridConfig(columns = 2, rows = 2)
        // Nine icons on a 3x3 page shrinking to 2x2: four stay, the rest need more pages.
        val items = (0 until 9).map { i -> app("i$i", i % 3, i / 3) }
        val result = migrateLayout(items, grid)
        assertEquals(9, result.items.size)
        assertEquals(items.map { it.id }.toSet(), result.items.map { it.id }.toSet())
        assertEquals(3, result.pages)
        assertValid(result.items, grid)
    }

    @Test
    fun anExistingPageWithRoomIsUsedBeforeANewOne() {
        val grid = GridConfig(columns = 2, rows = 2)
        val items = listOf(
            app("a", 0, 0), app("b", 1, 0), app("c", 0, 1), app("d", 1, 1), app("e", 2, 2),
            app("f", 0, 0, page = 1),
        )
        val result = migrateLayout(items, grid, pages = 2)
        assertEquals(1, result.items.single { it.id == "e" }.page)
        assertEquals(2, result.pages)
        assertValid(result.items, grid)
    }

    @Test
    fun aWidgetLargerThanTheGridShrinksOnlyToTheGrid() {
        val grid = GridConfig(columns = 3, rows = 4)
        val result = migrateLayout(listOf(widget("w", 0, 0, w = 5, h = 2)), grid)
        val w = result.items.single()
        assertEquals(3, w.spanCols)
        assertEquals(2, w.spanRows)
        assertValid(result.items, grid)
    }

    @Test
    fun emptyPagesTheUserMadeAreKept() {
        val result = migrateLayout(listOf(app("a", 0, 0)), GridConfig(), pages = 4)
        assertEquals(4, result.pages)
    }

    @Test
    fun dockOverflowLandsOnTheDesktop() {
        val grid = GridConfig(columns = 2, rows = 1)
        val dock = listOf(
            DockSlot(id = "s1", appKey = "pkg.one/.Main"),
            DockSlot(id = "s2", folder = HomeFolder(name = "Games", appKeys = listOf("x/.A", "y/.B"))),
            DockSlot(id = "s3"),
        )
        val incoming = dock.mapNotNull(::dockSlotAsHomeItem)
        assertEquals(2, incoming.size)
        val result = migrateLayout(listOf(app("a", 0, 0)), grid, incoming = incoming)
        assertEquals(3, result.items.size)
        assertEquals(2, result.pages)
        val folder = result.items.single { it.kind == HomeItemKind.FOLDER }
        assertEquals(listOf("x/.A", "y/.B"), folder.folder?.appKeys)
        assertValid(result.items, grid)
    }

    @Test
    fun droppingAnAppOnAnotherMakesAFolder() {
        val items = listOf(app("a", 0, 0), app("b", 1, 0))
        val result = resolveHomeDrop(items, draggedId = "b", col = 0, row = 0, columns = 4, rows = 4)
        val folder = result.single()
        assertEquals(HomeItemKind.FOLDER, folder.kind)
        assertEquals(listOf("pkg.a/.Main", "pkg.b/.Main"), folder.folder?.appKeys)
    }

    @Test
    fun droppingOnAWidgetChangesNothing() {
        val items = listOf(widget("w", 0, 0, 2, 2), app("b", 3, 3))
        val result = resolveHomeDrop(items, draggedId = "b", col = 1, row = 1, columns = 4, rows = 4)
        assertEquals(items, result)
    }

    @Test
    fun aFolderTakesNoMoreThanTwelveApps() {
        val full = HomeItem(
            id = "f",
            kind = HomeItemKind.FOLDER,
            col = 0,
            row = 0,
            folder = HomeFolder("Full", (1..12).map { "p$it/.M" }),
        )
        assertNull(dropAppOnHome(listOf(full), "new/.M", 0, 0, 0, 4, 4))
        assertNotNull(dropAppOnHome(listOf(full), "new/.M", 0, 1, 1, 4, 4))
    }

    @Test
    fun aFolderKeepsItsLastAppAndAnEmptyOneGoes() {
        val folder = HomeItem(
            id = "f",
            kind = HomeItemKind.FOLDER,
            col = 0,
            row = 0,
            folder = HomeFolder("Two", listOf("a/.M", "b/.M")),
        )
        val one = removeFolderApp(listOf(folder), "f", "a/.M")
        assertEquals(listOf("b/.M"), one.single().folder?.appKeys)
        assertTrue(removeFolderApp(one, "f", "b/.M").isEmpty())
    }

    @Test
    fun appKeysTellProfilesApart() {
        val personal = appKey("org.app", "org.app.Main", null)
        val work = appKey("org.app", "org.app.Main", 10)
        assertEquals("org.app/org.app.Main", personal)
        assertFalse(personal == work)
    }

    @Test
    fun tabsRememberTheAppNotItsActivity() {
        assertEquals("org.app", tabKeyOf("org.app/org.app.MainActivity"))
        assertEquals("org.app@10", tabKeyOf("org.app/org.app.MainActivity@10"))
        assertEquals("org.app", tabKeyOf("org.app"))
    }

    @Test
    fun shortcutsAndWidgetsNeverFoldIntoFolders() {
        val pinned = HomeItem(
            id = "s",
            kind = HomeItemKind.SHORTCUT,
            col = 1,
            row = 0,
            shortcut = PinnedShortcut("id", "org.web", null, "Page"),
        )
        val items = listOf(app("a", 0, 0), pinned)
        assertEquals(items, resolveHomeDrop(items, draggedId = "a", col = 1, row = 0, columns = 4, rows = 4))
        assertNull(dropAppOnHome(items, "x/.M", 0, 1, 0, 4, 4))
    }

    private fun folder(id: String, col: Int, row: Int, vararg keys: String, page: Int = 0) = HomeItem(
        id = id,
        kind = HomeItemKind.FOLDER,
        col = col,
        row = row,
        page = page,
        folder = HomeFolder(name = "F", appKeys = keys.toList()),
    )

    @Test
    fun movingAKeyInsideAFolderKeepsTheOthersInOrder() {
        val keys = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "a", "d"), moveKeyTo(keys, "a", 2))
        assertEquals(listOf("d", "a", "b", "c"), moveKeyTo(keys, "d", 0))
        assertEquals(listOf("a", "c", "d", "b"), moveKeyTo(keys, "b", 99))
        assertEquals(keys, moveKeyTo(keys, "x", 1))
    }

    @Test
    fun anAppDraggedOutOfAFolderLeavesItAndLandsOnTheEmptyCell() {
        val items = listOf(folder("f", 0, 0, "a", "b", "c"))
        val next = moveFolderAppToHome(items, "f", "b", 0, 2, 3, 4, 5)
        assertNotNull(next)
        next!!
        assertEquals(listOf("a", "c"), next.first { it.id == "f" }.folder!!.appKeys)
        val placed = next.first { it.kind == HomeItemKind.APP }
        assertEquals("b", placed.appKey)
        assertEquals(2 to 3, placed.col to placed.row)
        assertValid(next, GridConfig(columns = 4, rows = 5))
    }

    @Test
    fun theLastAppOutOfAFolderCanLandWhereTheFolderWas() {
        val items = listOf(folder("f", 1, 1, "a"))
        val next = moveFolderAppToHome(items, "f", "a", 0, 1, 1, 4, 5)!!
        assertEquals(1, next.size)
        assertEquals("a", next.single().appKey)
        assertEquals(HomeItemKind.APP, next.single().kind)
    }

    @Test
    fun aDropOntoAWidgetLeavesTheFolderAlone() {
        val items = listOf(folder("f", 0, 0, "a", "b"), widget("w", 2, 2, 2, 2))
        assertNull(moveFolderAppToHome(items, "f", "a", 0, 3, 3, 4, 5))
    }

    @Test
    fun anUninstalledAppLeavesTheDesktopFoldersAndDock() {
        val items = listOf(
            app("a", 0, 0),
            app("b", 1, 0),
            folder("f", 2, 0, "pkg.a/.Main", "pkg.b/.Main"),
            folder("g", 3, 0, "pkg.a/.Main"),
            app("w", 0, 1).copy(appKey = "pkg.a/.Main@11"),
        )
        val next = withoutPackage(items, "pkg.a", null)
        assertEquals(listOf("b", "f", "w"), next.map { it.id })
        assertEquals(listOf("pkg.b/.Main"), next.first { it.id == "f" }.folder!!.appKeys)
        // The same app in a work profile is another app and stays.
        assertEquals("pkg.a/.Main@11", next.first { it.id == "w" }.appKey)

        val dock = listOf(
            DockSlot("1", appKey = "pkg.a/.Main"),
            DockSlot("2", folder = HomeFolder("D", listOf("pkg.a/.Main", "pkg.c/.Main"))),
            DockSlot("3", appKey = "pkg.c/.Main"),
        )
        val dockNext = dockWithoutPackage(dock, "pkg.a", null)
        assertEquals(listOf("2", "3"), dockNext.map { it.id })
        assertEquals(listOf("pkg.c/.Main"), dockNext.first().folder!!.appKeys)
    }

    @Test
    fun packageKeysMatchOnlyTheirOwnProfile() {
        assertTrue(keyIsPackage("pkg.a/.Main", "pkg.a", null))
        assertFalse(keyIsPackage("pkg.a/.Main@11", "pkg.a", null))
        assertTrue(keyIsPackage("pkg.a/.Main@11", "pkg.a", 11))
        assertFalse(keyIsPackage("pkg.ab/.Main", "pkg.a", null))
    }

    @Test
    fun anOpenFolderIsOnlyAsWideAsItsApps() {
        assertEquals(listOf(1, 2, 2, 2, 3, 3, 3, 3, 3, 4, 4, 4), (1..12).map(::folderColumns))
    }
}
