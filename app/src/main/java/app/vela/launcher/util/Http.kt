/**
 * Opening web addresses for the feed, the reader and their pictures.
 */
package app.vela.launcher.util

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Follows a web address to where it leads. Old feeds and links often still say `http`, and Android
 * neither lets Vela use such unencrypted addresses nor follows a redirect from one kind to the
 * other by itself, so every `http` address, and every one a server sends Vela on to, is asked for
 * over `https` instead.
 */
object Http {

    private const val MAX_REDIRECTS = 6

    /** [url] over `https`; anything but an `http` address is returned as it is. */
    fun secure(url: String): String {
        if (!url.startsWith("http://", ignoreCase = true)) return url
        val rest = url.substring("http://".length)
        val host = rest.substringBefore('/').substringBefore('?')
        // Port 80 is plain http's own; https has another, which goes without saying.
        return "https://" + host.removeSuffix(":80") + rest.substring(host.length)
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
        var current = secure(url)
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
                current = secure(URL(URL(current), location).toString())
            } finally {
                if (!handedOver) connection.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }
}
