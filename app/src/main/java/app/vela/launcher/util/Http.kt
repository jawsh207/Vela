/**
 * Opening web addresses for the feed, the reader and their pictures.
 */
package app.vela.launcher.util

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Follows a web address to where it leads. Android doesn't follow a redirect between `http` and
 * `https` by itself, and old feeds and links often still say `http` for a site that has moved, so
 * redirects are followed here. Plain `http` is allowed, as in Loom, for sites that have nothing else.
 */
object Http {

    private const val MAX_REDIRECTS = 6

    /** What Vela calls itself to the websites it asks. */
    const val USER_AGENT = "Vela (Android launcher feed reader)"

    /**
     * The address meant by what someone typed: `https` when they gave no kind, and for `feed://`,
     * which only says that it is a feed. Null when it can't be a web address.
     */
    fun addressOf(typed: String): String? {
        val text = typed.trim()
        val address = when {
            text.startsWith("feed://", ignoreCase = true) -> "https://" + text.substring("feed://".length)
            "://" in text -> text
            else -> "https://$text"
        }
        val url = runCatching { URL(address) }.getOrNull() ?: return null
        val web = url.protocol.equals("http", ignoreCase = true) || url.protocol.equals("https", ignoreCase = true)
        return address.takeIf { web && !url.host.isNullOrBlank() && address.none(Char::isWhitespace) }
    }

    /**
     * Opens [url] and follows any redirects. The connection returned has answered, so its response
     * code can be read; the caller disconnects it. [setUp] is given each connection before it is
     * used, for headers and timeouts. [connect] opens one address; tests stand in for it.
     */
    fun open(
        url: String,
        connect: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
        setUp: HttpURLConnection.() -> Unit,
    ): HttpURLConnection {
        var current = url
        repeat(MAX_REDIRECTS) {
            val connection = connect(URL(current))
            var handedOver = false
            try {
                connection.setUp()
                connection.instanceFollowRedirects = false
                val location = when (connection.responseCode) {
                    301, 302, 303, 307, 308 -> connection.getHeaderField("Location")
                    else -> null
                }
                if (location == null) {
                    handedOver = true
                    return connection
                }
                current = URL(URL(current), location).toString()
            } finally {
                if (!handedOver) connection.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }
}

/**
 * Up to [limit] bytes of an answer; the rest is left unread. A read timeout starts over with every
 * byte, so a server that only trickles is given [maxNanos] for all of it.
 */
fun InputStream.readAtMost(limit: Int, maxNanos: Long = 30_000_000_000L): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    val deadline = System.nanoTime() + maxNanos
    while (out.size() < limit) {
        if (System.nanoTime() > deadline) throw IOException("Timed out")
        val read = read(buffer)
        if (read < 0) break
        out.write(buffer, 0, minOf(read, limit - out.size()))
    }
    return out.toByteArray()
}
