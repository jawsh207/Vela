/**
 * Reading RSS 2.0, RSS 1.0, Atom and JSON Feed into articles.
 */
package app.vela.launcher.feed

import android.util.Xml
import app.vela.launcher.data.FeedItem
import app.vela.launcher.data.FeedSource
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone

/**
 * A tolerant feed reader for RSS 2.0, RSS 1.0 (RDF) and Atom.
 *
 * It walks the document once, pulling out items/entries and the handful of fields the UI renders.
 * Namespace prefixes are ignored (namespace processing is on, so `content:encoded` arrives as
 * `encoded`), which is what makes one pass work across all three formats.
 */
object FeedParser {

    private val IMG_SRC = Regex("""<img[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val SCRIPT_OR_STYLE = Regex("(?is)<(script|style)[^>]*>.*?</\\1>")
    private val BREAKS = Regex("(?is)<br\\s*/?>|</p>")
    private val TAGS = Regex("(?s)<[^>]+>")
    private val SPACES = Regex("\\s+")

    /** Enough of any one field to show in the list. */
    private const val MAX_TEXT = 6_000

    /** Enough for a very long article. */
    private const val MAX_CONTENT = 200_000

    private val FALLBACK_DATE_FORMATS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm Z",
        "dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yy HH:mm:ss Z",
    )

    fun parse(source: FeedSource, input: InputStream): List<FeedItem> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, null)

        val items = ArrayList<FeedItem>(40)
        var guard = 0
        while (parser.eventType != XmlPullParser.END_DOCUMENT && guard < 2_000) {
            guard++
            if (parser.next() != XmlPullParser.START_TAG) continue
            if (parser.name == "item" || parser.name == "entry") {
                readItem(parser, source)?.let(items::add)
            }
        }
        return items
    }

    /**
     * JSON Feed 1.0/1.1, which is what some sites publish instead of RSS. Same normalised shape as
     * the XML reader, so the panel never knows which kind of feed it is showing.
     */
    fun parseJson(source: FeedSource, text: String): List<FeedItem> {
        val root = runCatching { org.json.JSONObject(text) }.getOrNull() ?: return emptyList()
        val items = root.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<FeedItem>(minOf(items.length(), 80))
        for (index in 0 until minOf(items.length(), 80)) {
            val obj = items.optJSONObject(index) ?: continue
            val title = obj.optString("title").trim()
            val link = obj.optString("url").takeIf { it.isNotBlank() }
                ?: obj.optString("external_url").takeIf { it.isNotBlank() }
            val content = obj.optString("content_html")
                .ifBlank { obj.optString("content_text") }
            val rawSummary = obj.optString("summary").ifBlank { content }
            val summary = stripHtml(rawSummary).takeIf { it.isNotBlank() }
            val image = obj.optString("image").takeIf { it.isNotBlank() }
                ?: obj.optString("banner_image").takeIf { it.isNotBlank() }
                ?: IMG_SRC.find(content)?.groupValues?.getOrNull(1)
            val published = obj.optString("date_published")
                .ifBlank { obj.optString("date_modified") }
            out += FeedItem(
                id = obj.optString("id").ifBlank { link ?: "${source.id}:$index" },
                sourceId = source.id,
                sourceName = source.name,
                title = title.ifBlank { summary?.take(90) ?: "Untitled" },
                link = link,
                summary = summary,
                imageUrl = image,
                publishedAt = parseDate(published),
                content = content.ifBlank { rawSummary }.takeIf { it.isNotBlank() },
            )
        }
        return out
    }

    private fun readItem(parser: XmlPullParser, source: FeedSource): FeedItem? {
        val itemTag = parser.name
        val itemDepth = parser.depth

        var title = ""
        var link: String? = null
        var summary: String? = null
        var content: String? = null
        var publishedRaw: String? = null
        var imageUrl: String? = null
        var guid: String? = null
        val alternateLinks = ArrayList<String>(2)

        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == itemDepth && parser.name == itemTag) break
            if (event != XmlPullParser.START_TAG) continue

            when (parser.name) {
                "title" -> if (title.isEmpty()) title = readText(parser)

                "link" -> {
                    val href = parser.getAttributeValue(null, "href")
                    if (href != null) {
                        val rel = parser.getAttributeValue(null, "rel")
                        if (rel == null || rel == "alternate") alternateLinks += href
                        skipElement(parser)
                    } else {
                        val text = readText(parser)
                        if (text.isNotEmpty() && link == null) link = text
                    }
                }

                "guid", "id" -> if (guid == null) guid = readText(parser)

                "pubDate", "published", "updated", "issued", "created", "date", "modified" ->
                    if (publishedRaw == null) publishedRaw = readText(parser)

                "description", "summary", "encoded", "content" -> {
                    val raw = readText(parser, MAX_CONTENT)
                    if (summary.isNullOrBlank() && raw.isNotBlank()) summary = raw.take(MAX_TEXT)
                    // A feed can give both a teaser and the whole article; the longer is the article.
                    if (raw.length > content.orEmpty().length) content = raw
                    if (imageUrl == null) {
                        imageUrl = IMG_SRC.find(raw)?.groupValues?.getOrNull(1)
                    }
                }

                "enclosure", "thumbnail", "image" -> {
                    val url = parser.getAttributeValue(null, "url")
                        ?: parser.getAttributeValue(null, "href")
                    val type = parser.getAttributeValue(null, "type")
                    if (url != null) {
                        if (imageUrl == null && (type == null || type.startsWith("image"))) {
                            imageUrl = url
                        }
                        skipElement(parser)
                    } else {
                        val raw = readText(parser)
                        if (summary.isNullOrBlank() && raw.isNotBlank()) summary = raw
                    }
                }
            }
        }

        val cleanSummary = summary?.let(::stripHtml)?.takeIf { it.isNotBlank() }
        val finalLink = link ?: alternateLinks.firstOrNull()
        val finalTitle = title.trim().ifBlank { cleanSummary?.take(90) ?: "Untitled" }
        val publishedAt = parseDate(publishedRaw)

        return FeedItem(
            id = guid ?: finalLink ?: "${source.id}:$finalTitle:$publishedAt",
            sourceId = source.id,
            sourceName = source.name,
            title = finalTitle,
            link = finalLink,
            summary = cleanSummary,
            imageUrl = imageUrl,
            publishedAt = publishedAt,
            content = content,
        )
    }

    /** Reads a text-only element, up to [limit] characters, and leaves the parser on its end tag. */
    private fun readText(parser: XmlPullParser, limit: Int = MAX_TEXT): String {
        val depth = parser.depth
        val builder = StringBuilder()
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth == depth) break
            if (event == XmlPullParser.TEXT) {
                builder.append(parser.text)
                if (builder.length > limit) break
            }
        }
        return builder.toString().trim()
    }

    /** Skips the element the parser is currently on, including any children. */
    private fun skipElement(parser: XmlPullParser) {
        val depth = parser.depth
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) return
            if (event == XmlPullParser.END_TAG && parser.depth == depth) return
        }
    }

    private fun stripHtml(raw: String): String = raw
        .replace(SCRIPT_OR_STYLE, " ")
        .replace(BREAKS, " ")
        .replace(TAGS, " ")
        .replace("&nbsp;", " ")
        .replace("&#160;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace(SPACES, " ")
        .trim()

    private fun parseDate(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val value = raw.trim()

        runCatching { return Instant.parse(value).toEpochMilli() }
        runCatching { return OffsetDateTime.parse(value).toInstant().toEpochMilli() }
        runCatching {
            return ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }

        FALLBACK_DATE_FORMATS.forEach { pattern ->
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = true
                }.parse(value)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }
}
