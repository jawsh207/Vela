/** Checks when a saved icon still counts, and that the others are cleared away. */
package app.vela.launcher.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IconFilesTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun anIconIsFoundAgainOnlyWhileNothingAboutItChanged() {
        val name = iconFileName("p/a", "/data/app/x/base.apk", "168|round")
        assertEquals(name, iconFileName("p/a", "/data/app/x/base.apk", "168|round"))
        assertNotEquals("another app", name, iconFileName("p/b", "/data/app/x/base.apk", "168|round"))
        assertNotEquals("another profile's copy", name, iconFileName("p/a@10", "/data/app/x/base.apk", "168|round"))
        assertNotEquals("updated", name, iconFileName("p/a", "/data/app/y/base.apk", "168|round"))
        assertNotEquals("another shape", name, iconFileName("p/a", "/data/app/x/base.apk", "168|square"))
        assertTrue("safe as a file name", name.matches(Regex("[0-9a-f]{32}\\.png")))
    }

    @Test
    fun onlyIconsInUseAreKept() {
        listOf("a.png", "b.png", "c.png.tmp").forEach { folder.newFile(it) }
        IconFiles(folder.root).keepOnly(setOf("a.png", "new.png"))
        assertEquals(listOf("a.png"), folder.root.list()?.toList())
    }
}
