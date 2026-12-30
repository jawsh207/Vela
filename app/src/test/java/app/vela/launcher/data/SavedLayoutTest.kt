/** Checks that what is saved, in the settings file and in backups, is read back the same. */
package app.vela.launcher.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import app.vela.launcher.data.Prefs.Companion.saveHome
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedLayoutTest {

    private val desktop = listOf(
        HomeItem("a", HomeItemKind.APP, 0, 0, appKey = "p/a"),
        HomeItem("f", HomeItemKind.FOLDER, 1, 0, folder = HomeFolder("Games", listOf("p/a", "q/b@10"), smart = true)),
        HomeItem("w", HomeItemKind.WIDGET, 0, 1, page = 1, appWidgetId = 7, spanCols = 3, spanRows = 2, widgetProvider = "w/w.P"),
        HomeItem("s", HomeItemKind.SHORTCUT, 2, 2, page = 1, shortcut = PinnedShortcut("id", "p", 10L, "Chat")),
    )

    @Test
    fun theDesktop() = assertEquals(desktop, Prefs.decodeHome(Prefs.encodeHome(desktop)))

    @Test
    fun theDock() {
        val dock = listOf(
            DockSlot("app:p/a", appKey = "p/a"),
            DockSlot("x", folder = HomeFolder("Work", listOf("p/a", "q/b"))),
        )
        assertEquals(dock, Prefs.decodeDock(Prefs.encodeDock(dock)))
    }

    @Test
    fun theDockOfTheFirstBackups() =
        assertEquals(listOf("p/a", "q/b"), Prefs.dockFromJson(JSONArray("""["p/a","q/b"]""")).map { it.appKey })

    @Test
    fun tabsFeedsAndNames() {
        val tabs = listOf(DrawerTab("t", "Bank", setOf("p", "q@10")))
        assertEquals(tabs, Prefs.decodeTabs(Prefs.encodeTabs(tabs)))
        val feeds = listOf(FeedSource("1", "One", "https://a.example"), FeedSource("2", "Two", "https://b.example", "News"))
        assertEquals(feeds, Prefs.decodeFeeds(Prefs.encodeFeeds(feeds)))
        val names = mapOf("p/a" to "Mail \"work\"")
        assertEquals(names, Prefs.decodeLabels(Prefs.encodeLabels(names)))
    }

    @Test
    fun whatCantBeReadIsEmptyRatherThanAnError() {
        assertTrue(Prefs.decodeHome("{broken").isEmpty())
        assertTrue(Prefs.decodeDock("{broken").isEmpty())
        assertTrue(Prefs.decodeTabs("{broken").isEmpty())
        assertTrue(Prefs.decodeFeeds("{broken").isEmpty())
    }

    @Test
    fun aDamagedDesktopIsReadUpToTheDamage() {
        val whole = Prefs.encodeHome(desktop)
        assertEquals(desktop.take(3), Prefs.decodeHome(whole.dropLast(10)))
    }

    @Test
    fun aDamagedDesktopIsPutAsideBeforeItIsSavedOver() {
        val damaged = Prefs.encodeHome(desktop).dropLast(10)
        val prefs = mutablePreferencesOf(Prefs.KEY_HOME to damaged)
        prefs.saveHome(desktop.take(1))
        prefs.saveHome(desktop.take(2))
        assertEquals("a good one doesn't replace it", damaged, prefs[Prefs.KEY_HOME_DAMAGED])
        assertEquals(desktop.take(2), Prefs.decodeHome(prefs[Prefs.KEY_HOME]))
    }

    @Test
    fun savingTakesOutEmptyPagesAndKeepsTheOthersIds() {
        val prefs = mutablePreferencesOf()
        prefs.saveHome(desktop)
        prefs.saveHome(desktop.filter { it.page == 1 })
        val layout = Prefs.decodeLayout(prefs)
        assertEquals(listOf(0, 0), layout.homeItems.map { it.page })
        assertEquals(listOf(1), layout.pageIds)
    }

    @Test
    fun aBackupsFeedMarksAndStories() {
        val raw = """{"version":2,"starred":["s"],"read":["r"],"starredStories":[{"id":"s","sourceId":"f","sourceName":"F","title":"T"}]}"""
        val (marks, stories) = Prefs.backedUpFeed(raw)!!
        assertEquals(FeedMarkSets(starred = setOf("s"), read = setOf("r")), marks)
        assertEquals(listOf("T"), stories.map { it.title })
        assertTrue("an older backup", Prefs.backedUpFeed("""{"version":2,"starred":["s"]}""")!!.second.isEmpty())
        assertEquals(null, Prefs.backedUpFeed("""{"version":99}"""))
        assertEquals(null, Prefs.backedUpFeed("not a backup"))
    }
}
