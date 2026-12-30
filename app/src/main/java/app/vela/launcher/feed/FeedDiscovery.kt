/**
 * Finding a website's feed when the person types the site's address instead.
 */
package app.vela.launcher.feed

import app.vela.launcher.util.Http
import app.vela.launcher.util.readAtMost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

/**
 * Turning "the address of a site" into "the address of its feed", the way Loom lets you add either.
 *
 * The page is fetched once and its `<link rel="alternate">` tags are read; if the address is already
 * a feed (XML or JSON), it is returned unchanged. A site that advertises nothing falls back to the
 * address the user typed, so a wrong guess still shows up as a broken source rather than vanishing.
 */
object FeedDiscovery {

    private val LINK_TAG = Regex("""<link[^>]+>""", RegexOption.IGNORE_CASE)
    private val REL_ALTERNATE = Regex("""rel\s*=\s*["']?alternate["']?""", RegexOption.IGNORE_CASE)
    private val FEED_TYPE = Regex(
        """type\s*=\s*["'](application/(?:rss|atom)\+xml|application/feed\+json|application/json)["']""",
        RegexOption.IGNORE_CASE,
    )
    private val HREF = Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    suspend fun resolve(url: String): String = withContext(Dispatchers.IO) {
        runCatching {
            val body = fetch(url) ?: return@runCatching url
            val head = body.trimStart()
            // Already a feed: XML, or a JSON Feed document.
            if (head.startsWith("<?xml") || head.startsWith("<rss") || head.startsWith("<feed") ||
                head.startsWith("<rdf:RDF")
            ) {
                return@runCatching url
            }
            if (head.startsWith("{") && body.contains("\"items\"")) return@runCatching url

            LINK_TAG.findAll(body).firstNotNullOfOrNull { tag ->
                val value = tag.value
                if (!REL_ALTERNATE.containsMatchIn(value) || !FEED_TYPE.containsMatchIn(value)) {
                    null
                } else {
                    HREF.find(value)?.groupValues?.getOrNull(1)?.let { href ->
                        runCatching { URL(URL(url), href).toString() }.getOrNull()
                    }
                }
            } ?: url
        }.getOrDefault(url)
    }

    private fun fetch(url: String): String? = runCatching {
        val connection = Http.open(url) {
            connectTimeout = 10_000
            readTimeout = 10_000
            useCaches = false
            setRequestProperty("User-Agent", Http.USER_AGENT)
            setRequestProperty(
                "Accept",
                "text/html, application/xhtml+xml, application/atom+xml, application/rss+xml, " +
                    "application/feed+json, */*;q=0.8",
            )
        }
        try {
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.use { it.readAtMost(MAX_PAGE_BYTES).toString(Charsets.UTF_8) }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private const val MAX_PAGE_BYTES = 512 * 1024
}
