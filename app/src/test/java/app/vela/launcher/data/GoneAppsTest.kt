/** Checks what goes from the home screen and dock with apps and shortcuts that are gone. */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoneAppsTest {

    private fun widget(id: String, provider: String?) =
        HomeItem(id = id, kind = HomeItemKind.WIDGET, col = 0, row = 0, appWidgetId = 5, widgetProvider = provider)

    private fun pin(id: String, app: String = "p", profile: Long? = null) = PinnedShortcut(id, app, profile, id)

    @Test
    fun anUninstalledAppsWidgetsGo() {
        val items = listOf(widget("mine", "p/p.Widget"), widget("other", "pq/p.Widget"), widget("unknown", null))
        assertEquals(listOf("other", "unknown"), withoutPackage(items, "p", serial = null).map { it.id })
        assertEquals("the work copy has none here", items, withoutPackage(items, "p", serial = 10L))
    }

    @Test
    fun whatARemovedProfileHadGoes() {
        fun app(id: String, key: String) = HomeItem(id = id, kind = HomeItemKind.APP, col = 0, row = 0, appKey = key)
        fun folder(id: String, vararg keys: String) =
            HomeItem(id = id, kind = HomeItemKind.FOLDER, col = 0, row = 0, folder = HomeFolder(id, keys.toList()))
        fun shortcut(id: String, profile: Long?) =
            HomeItem(id = id, kind = HomeItemKind.SHORTCUT, col = 0, row = 0, shortcut = pin(id, profile = profile))
        val items = listOf(
            app("own", "p/a"),
            app("work", "p/a@10"),
            app("private", "p/a@11"),
            folder("mixed", "p/a@10", "p/a"),
            folder("all work", "p/a@10", "q/a@10"),
            shortcut("own pin", null),
            shortcut("work pin", 10L),
            widget("widget", "p/w"),
        )
        val slots = listOf(DockSlot("1", appKey = "p/a"), DockSlot("2", appKey = "p/b@12"))
        assertEquals(setOf(10L, 11L, 12L), profilesUsed(items, slots))

        val left = withoutProfiles(items, setOf(10L, 12L))
        assertEquals(listOf("own", "private", "mixed", "own pin", "widget"), left.map { it.id })
        assertEquals(listOf("p/a"), left.first { it.id == "mixed" }.folder?.appKeys)
        assertEquals(listOf("1"), dockWithoutProfiles(slots, setOf(10L, 12L)).map { it.id })
        assertEquals(items, withoutProfiles(items, emptySet()))
    }

    @Test
    fun onlyWidgetsWithoutAPlaceAreAbandoned() {
        val items = listOf(widget("placed", "p/w").copy(appWidgetId = 1), widget("placeholder", "p/w").copy(appWidgetId = -1))
        assertEquals(listOf(4), abandonedWidgets(listOf(1, 2, 3, 4), items, feedWidgetId = 2, waiting = setOf(3)))
        assertEquals(emptyList<Int>(), abandonedWidgets(emptyList(), items, feedWidgetId = -1, waiting = emptySet()))
    }

    @Test
    fun aRestoredDockHasOnlyInstalledApps() {
        val slots = listOf(
            DockSlot("1", appKey = "p/a"),
            DockSlot("2", appKey = "gone/a"),
            DockSlot("3", folder = HomeFolder("F", listOf("gone/a", "p/a"))),
            DockSlot("4", folder = HomeFolder("G", listOf("gone/a"))),
        )
        val kept = dockWithInstalled(slots, InstalledApps(setOf("p/a")))
        assertEquals(listOf("1", "3"), kept.map { it.id })
        assertEquals(listOf("p/a"), kept.last().folder?.appKeys)
        assertEquals(slots, dockWithInstalled(slots, InstalledApps(emptySet())))
    }

    @Test
    fun appsOfALockedProfileAreNotTakenForMissing() {
        val installed = InstalledApps(keys = setOf("p/a"), shutProfiles = setOf(11L))
        val slots = listOf(DockSlot("1", appKey = "secret/a@11"), DockSlot("2", appKey = "gone/a@10"))
        assertEquals(listOf("1"), dockWithInstalled(slots, installed).map { it.id })

        fun app(id: String, key: String) = HomeItem(id = id, kind = HomeItemKind.APP, col = 0, row = 0, appKey = key)
        fun pinned(id: String, pin: PinnedShortcut) =
            HomeItem(id = id, kind = HomeItemKind.SHORTCUT, col = 0, row = 0, shortcut = pin)
        val items = listOf(
            app("here", "p/a"),
            app("locked", "secret/a@11"),
            app("gone", "gone/a"),
            pinned("pin here", pin("x")),
            pinned("pin locked", pin("y", app = "secret", profile = 11L)),
            pinned("pin gone", pin("z", app = "gone")),
            widget("widget", "gone/w"),
        )
        assertEquals(
            listOf("here", "locked", "pin here", "pin locked", "widget"),
            homeWithInstalled(items, installed).map { it.id },
        )
    }

    @Test
    fun onlyAppsThatLostAShortcutAreTold() {
        val before = listOf(pin("a"), pin("b"), pin("c", app = "q"), pin("d", profile = 10L))
        val now = listOf(pin("b"), pin("c", app = "q"), pin("new", app = "q"))
        assertEquals(
            setOf(PinnedIds("p", null, listOf("b")), PinnedIds("p", 10L, emptyList())),
            shortcutsToRepin(before, now).toSet(),
        )
        assertTrue(shortcutsToRepin(before, before.reversed()).isEmpty())
    }
}
