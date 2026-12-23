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
    fun aRestoredDockHasOnlyInstalledApps() {
        val slots = listOf(
            DockSlot("1", appKey = "p/a"),
            DockSlot("2", appKey = "gone/a"),
            DockSlot("3", folder = HomeFolder("F", listOf("gone/a", "p/a"))),
            DockSlot("4", folder = HomeFolder("G", listOf("gone/a"))),
        )
        val kept = dockWithInstalled(slots, setOf("p/a"))
        assertEquals(listOf("1", "3"), kept.map { it.id })
        assertEquals(listOf("p/a"), kept.last().folder?.appKeys)
        assertEquals(slots, dockWithInstalled(slots, emptySet()))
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
