/**
 * Reading RSS 2.0, RSS 1.0, Atom and JSON Feed into articles.
 */
package app.vela.launcher.feed

import android.util.Xml
import app.vela.launcher.data.FeedItem
import app.vela.launcher.data.FeedSource
import org.jsoup.parser.Parser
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
    private val SPACES = Regex("[\\s\u00A0]+")

    /** The tags a title is sometimes given. Only these go: a title can be about "List<String>" too. */
    private val TITLE_TAGS = Regex("(?i)</?(a|abbr|b|br|cite|code|em|i|mark|q|s|small|span|strong|sub|sup|u)(\\s[^>]*)?/?>")

    /** Media RSS, which many feeds give their pictures in. */
    private const val MEDIA = "http://search.yahoo.com/mrss"
    private val NOT_A_PICTURE = Regex("(?i)\\.(mp4|m4v|webm|mov|mp3|m4a|ogg)(\\?|$)")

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

    fun parse(source: FeedSource, input: InputStream): List<FeedItem> = parse(source, input, Xml.newPullParser())

    /** The same with a [parser] given, so that tests can run without Android's. */
    internal fun parse(source: FeedSource, input: InputStream, parser: XmlPullParser): List<FeedItem> {
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input, null)

        val items = ArrayList<FeedItem>(40)
        var guard = 0
        while (parser.eventType != XmlPullParser.END_DOCUMENT && guard < 2_000) {
            guard++
            try {
                if (parser.next() != XmlPullParser.START_TAG) continue
                if (parser.name == "item" || parser.name == "entry") {
                    readItem(parser, source)?.let(items::add)
                }
            } catch (broken: Exception) {
                // A mistake further on, or a feed so long that its end was left out: the newest stories
                // come first, and those before it are fine.
                if (items.isEmpty()) throw broken
                break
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
            val title = plainTitle(obj.optString("title"))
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
        var updatedRaw: String? = null
        var imageUrl: String? = null
        var guid: String? = null
        var mediaText: String? = null
        val alternateLinks = ArrayList<String>(2)

        while (true) {
            val event = parser.next()
            // Cut off in the middle: half a story isn't one.
            if (event == XmlPullParser.END_DOCUMENT) return null
            if (event == XmlPullParser.END_TAG && parser.depth == itemDepth && parser.name == itemTag) break
            if (event != XmlPullParser.START_TAG) continue

            // Media RSS has a "content", "title" and "description" of its own, which are about the
            // picture and not the story.
            if (parser.namespace.orEmpty().startsWith(MEDIA)) {
                when (parser.name) {
                    // What is inside these is looked at too.
                    "group" -> Unit
                    "content", "thumbnail" -> if (imageUrl == null) imageUrl = mediaPicture(parser)
                    "description" -> mediaText = mediaText ?: readText(parser)
                    else -> skipElement(parser)
                }
                continue
            }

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

                "pubDate", "published", "issued", "created", "date" ->
                    if (publishedRaw == null) publishedRaw = readText(parser)

                "updated", "modified" -> if (updatedRaw == null) updatedRaw = readText(parser)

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

        val cleanSummary = (summary?.takeIf { it.isNotBlank() } ?: mediaText)?.let(::stripHtml)?.takeIf { it.isNotBlank() }
        val finalLink = link ?: alternateLinks.firstOrNull()
        val finalTitle = plainTitle(title).ifBlank { cleanSummary?.take(90) ?: "Untitled" }
        // When it was last edited only counts for a story that doesn't say when it came out.
        val publishedAt = parseDate(publishedRaw) ?: parseDate(updatedRaw)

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

    /** The address of a Media RSS element's picture; null when it is a video or a sound. */
    private fun mediaPicture(parser: XmlPullParser): String? {
        val url = parser.getAttributeValue(null, "url")?.takeIf { it.isNotBlank() } ?: return null
        if (parser.name == "thumbnail") return url
        val kind = parser.getAttributeValue(null, "medium") ?: parser.getAttributeValue(null, "type")?.substringBefore('/')
        val picture = if (kind == null) !NOT_A_PICTURE.containsMatchIn(url) else kind == "image"
        return url.takeIf { picture }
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
                // The rest is passed over, not left for the caller to trip on.
                if (builder.length <= limit) builder.append(parser.text)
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

    /** The words of some HTML, on one line, with codes like `&#8217;` turned into what they stand for. */
    internal fun stripHtml(raw: String): String =
        Parser.unescapeEntities(raw.replace(SCRIPT_OR_STYLE, " ").replace(BREAKS, " ").replace(TAGS, " "), false)
            .replace(SPACES, " ")
            .trim()

    /** A title without the codes and the bold or italic marks some feeds leave in it. */
    internal fun plainTitle(raw: String): String =
        Parser.unescapeEntities(raw.replace(TITLE_TAGS, ""), false).replace(SPACES, " ").trim()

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
