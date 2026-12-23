/**
 * Pulling the article out of a web page, the way Firefox's Reader View does, with Readability4J.
 */
package app.vela.launcher.feed

import app.vela.launcher.util.Http
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URL
import java.nio.charset.Charset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.dankito.readability4j.Readability4J
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities

/** An article pulled out of its page: the readable HTML, ready to be turned into blocks. */
data class ReaderArticle(
    val title: String,
    val byline: String?,
    val html: String,
    val baseUrl: String,
)

/**
 * The reader, built the way Loom's is: the page is parsed with jsoup and the article is found by
 * Readability4J, a port of the algorithm behind Firefox's Reader View — the same library, and the
 * same version, Loom uses. A page Readability4J cannot make sense of falls back to Loom's own rule:
 * the element with the most paragraph text.
 *
 * Both passes Readability needs run first: lazy-loaded pictures have their real address copied
 * into `src`, and every link and picture is made absolute (Readability4J's own conversion drops a
 * URL's port).
 */
object ReaderExtractor {

    private const val MAX_PAGE_BYTES = 8 * 1024 * 1024

    /** Less readable text than this means extraction didn't find the article. */
    private const val MIN_TEXT = 280

    suspend fun load(url: String): Result<ReaderArticle> = withContext(Dispatchers.IO) {
        runCatching {
            val page = fetch(url) ?: error("Could not open this page")
            val doc = Jsoup.parse(page.body.inputStream(), page.charset?.name(), page.url)
            extract(doc, page.url) ?: error("This page has no readable text")
        }
    }

    /**
     * An article from the text its feed carries, for when the web page can't be read: [html] as the
     * feed gives it, or else the plain [summary] shown in the list. Null when there is neither.
     */
    fun fromFeed(title: String, html: String?, summary: String?, baseUrl: String?): ReaderArticle? {
        val body = html?.takeIf { it.isNotBlank() }
            ?: summary?.takeIf { it.isNotBlank() }?.let { "<p>${Entities.escape(it)}</p>" }
            ?: return null
        return ReaderArticle(title = title, byline = null, html = body, baseUrl = baseUrl.orEmpty())
    }

    fun extract(html: String, baseUrl: String): ReaderArticle? =
        extract(Jsoup.parse(html, baseUrl), baseUrl)

    fun extract(doc: Document, url: String): ReaderArticle? {
        lazyLoadedImages(doc)
        absoluteUrls(doc)
        try {
            val article = Readability4J(url, doc.outerHtml()).parse()
            val html = article.content
            val text = article.textContent.orEmpty().trim()
            if (html != null && text.length >= MIN_TEXT) {
                return ReaderArticle(
                    title = article.title?.trim().orEmpty().ifEmpty { doc.title() },
                    byline = article.byline?.trim()?.takeIf { it.isNotEmpty() && it.length < 120 },
                    html = html,
                    baseUrl = url,
                )
            }
        } catch (ignored: Throwable) {
            // Readability4J can choke on a badly broken page; the fallback below covers it.
        }
        return fallback(doc, url)
    }

    /** Many sites only fill in real image URLs from JavaScript; take them from data-* attrs. */
    private fun lazyLoadedImages(doc: Document) {
        for (img in doc.select("img")) {
            val src = img.attr("src")
            val real = listOf("data-src", "data-lazy-src", "data-original", "data-url")
                .map { img.attr(it) }.firstOrNull { it.isNotBlank() }
                ?: img.attr("data-srcset").ifBlank { img.attr("srcset") }
                    .split(',').map { it.trim().substringBefore(' ') }
                    .lastOrNull { it.isNotBlank() }
            if (real != null && (src.isBlank() || src.startsWith("data:"))) {
                img.attr("src", real)
            }
        }
        // <noscript> often holds the non-JavaScript version of an image.
        for (ns in doc.select("noscript")) {
            val inner = Jsoup.parseBodyFragment(ns.html()).select("img").firstOrNull()
            if (inner != null && ns.parent() != null) ns.replaceWith(inner)
        }
    }

    /** Makes links and picture sources absolute before Readability4J sees them. */
    private fun absoluteUrls(doc: Document) {
        for (attr in listOf("src", "href", "poster")) {
            for (el in doc.select("[$attr]")) {
                val abs = el.absUrl(attr)
                if (abs.isNotEmpty()) el.attr(attr, abs)
            }
        }
        for (el in doc.select("[srcset]")) {
            el.attr(
                "srcset",
                el.attr("srcset").split(',').filter { it.isNotBlank() }.joinToString(", ") { part ->
                    val bits = part.trim().split(Regex("\\s+"), limit = 2)
                    val abs = runCatching { URL(URL(doc.location()), bits[0]) }
                        .getOrNull()?.toString() ?: bits[0]
                    if (bits.size > 1) "$abs ${bits[1]}" else abs
                },
            )
        }
    }

    /** Picks the element with the most paragraph text. */
    private fun fallback(doc: Document, url: String): ReaderArticle? {
        doc.select(
            "script, style, nav, header, footer, aside, form, iframe, noscript, " +
                "[role=navigation], [aria-hidden=true], .comments, #comments",
        ).remove()
        var best: Element? = null
        var bestScore = 0
        for (candidate in doc.select("article, main, [role=main], div, section")) {
            val score = candidate.select("> p, > div > p").sumOf { it.text().length }
            if (score > bestScore) {
                bestScore = score
                best = candidate
            }
        }
        val el = best ?: return null
        if (el.text().length < MIN_TEXT) return null
        return ReaderArticle(
            title = doc.selectFirst("meta[property=og:title]")?.attr("content")
                ?.takeIf { it.isNotBlank() } ?: doc.title(),
            byline = doc.selectFirst("meta[name=author]")?.attr("content")
                ?.takeIf { it.isNotBlank() },
            html = el.outerHtml(),
            baseUrl = url,
        )
    }

    private class Page(val body: ByteArray, val charset: Charset?, val url: String)

    private fun fetch(url: String): Page? = runCatching {
        val connection = Http.open(url) {
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "Vela (Android launcher feed reader)")
            setRequestProperty("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5")
        }
        try {
            if (connection.responseCode !in 200..299) return null
            val charset = connection.contentType
                ?.let { CHARSET.find(it) }
                ?.groupValues?.getOrNull(1)
                ?.let { name -> runCatching { Charset.forName(name) }.getOrNull() }
            Page(
                body = connection.inputStream.use { it.readLimited(MAX_PAGE_BYTES) },
                charset = charset,
                url = connection.url.toString(),
            )
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun InputStream.readLimited(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val read = read(buffer)
            if (read <= 0) break
            out.write(buffer, 0, minOf(read, limit - out.size()))
        }
        return out.toByteArray()
    }

    private val CHARSET = Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE)
}
