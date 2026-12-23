/** Checks how typed addresses are completed and how redirects are followed. */
package app.vela.launcher.util

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpTest {

    private class Answer(url: URL, private val status: Int, private val location: String?) : HttpURLConnection(url) {
        var closed = false
        override fun getResponseCode() = status
        override fun getHeaderField(name: String?): String? = location.takeIf { name == "Location" }
        override fun connect() = Unit
        override fun usingProxy() = false
        override fun disconnect() {
            closed = true
        }
    }

    private val opened = mutableListOf<Answer>()

    private fun open(url: String, answers: Map<String, Pair<Int, String?>>) = Http.open(
        url,
        connect = { address ->
            val (status, location) = answers.getValue(address.toString())
            Answer(address, status, location).also(opened::add)
        },
    ) { connectTimeout = 5 }

    @Test
    fun typedAddressesAreCompleted() {
        assertEquals("https://a.example/feed", Http.addressOf(" a.example/feed "))
        assertEquals("https://a.example/feed", Http.addressOf("feed://a.example/feed"))
        assertEquals("http://a.example/", Http.addressOf("http://a.example/"))
        assertNull(Http.addressOf(""))
        assertNull(Http.addressOf("not an address"))
        assertNull(Http.addressOf("ftp://a.example/"))
    }

    @Test
    fun redirectsAreFollowedBetweenHttpAndHttps() {
        val end = open(
            "http://a.example/old",
            mapOf(
                "http://a.example/old" to (301 to "https://a.example/old"),
                "https://a.example/old" to (302 to "http://b.example/new/"),
                "http://b.example/new/" to (302 to "feed.xml"),
                "http://b.example/new/feed.xml" to (200 to null),
            ),
        )
        assertEquals("http://b.example/new/feed.xml", end.url.toString())
        assertEquals(5, end.connectTimeout)
        assertEquals(listOf(true, true, true, false), opened.map { it.closed })
    }

    @Test
    fun otherAnswersAreLeftToTheCaller() {
        assertEquals(304, open("https://a.example/", mapOf("https://a.example/" to (304 to null))).responseCode)
        assertEquals(404, open("https://a.example/", mapOf("https://a.example/" to (404 to null))).responseCode)
    }

    @Test
    fun aRedirectLoopEnds() {
        assertThrows(IOException::class.java) {
            open("https://a.example/", mapOf("https://a.example/" to (302 to "/")))
        }
        assertTrue(opened.all { it.closed })
    }
}
