/** Checks which apps get a notification dot as notifications come and go. */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotifiedAppsTest {

    private val notified = NotifiedApps()

    @Test
    fun anAppKeepsItsDotUntilItsLastNotificationGoes() {
        notified.add("1", "mail")
        notified.add("2", "mail")
        notified.add("3", "chat@10")
        assertEquals(setOf("mail", "chat@10"), notified.apps)
        assertTrue(notified.remove("1"))
        assertEquals(setOf("mail", "chat@10"), notified.apps)
        assertTrue(notified.remove("2"))
        assertEquals(setOf("chat@10"), notified.apps)
    }

    @Test
    fun postingTheSameOneAgainCountsOnce() {
        notified.add("1", "music")
        assertTrue("1" in notified)
        notified.add("1", "music")
        notified.remove("1")
        assertTrue(notified.apps.isEmpty())
        assertFalse("not known any more", notified.remove("1"))
    }
}
