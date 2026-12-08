/**
 * OPML import and export, so a list of feeds can move to or from another reader.
 */
package app.vela.launcher.feed

import android.util.Xml
import app.vela.launcher.data.FeedSource
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.util.UUID

/**
 * OPML, the interchange format every feed reader uses for a subscription list.
 *
 * Folder groups become nested outlines on the way out and are read back as [FeedSource.folder], so
 * Loom's import/export behaviour carries over. Only what Vela understands is written: feed name,
 * URL and folder.
 */
object Opml {

    fun write(feeds: List<FeedSource>): String {
        val builder = StringBuilder()
        builder.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        builder.append("<opml version=\"2.0\">\n")
        builder.append("  <head><title>Vela feeds</title></head>\n")
        builder.append("  <body>\n")

        val grouped = feeds.groupBy { it.folder?.trim()?.takeIf { folder -> folder.isNotEmpty() } }
        grouped.forEach { (folder, sources) ->
            if (folder == null) {
                sources.forEach { builder.append(feedOutline(it, "    ")) }
            } else {
                builder.append("    <outline text=\"").append(escape(folder))
                    .append("\" title=\"").append(escape(folder)).append("\">\n")
                sources.forEach { builder.append(feedOutline(it, "      ")) }
                builder.append("    </outline>\n")
            }
        }

        builder.append("  </body>\n</opml>\n")
        return builder.toString()
    }

    fun read(text: String): List<FeedSource> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(text))

        val feeds = ArrayList<FeedSource>(24)
        // Folder names still open, with the element depth they were opened at.
        val folders = ArrayList<Pair<Int, String>>()

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            if (parser.name != "outline") continue

            val url = parser.getAttributeValue(null, "xmlUrl")
                ?: parser.getAttributeValue(null, "xmlurl")
            val title = parser.getAttributeValue(null, "text")
                ?: parser.getAttributeValue(null, "title")

            while (folders.isNotEmpty() && folders.last().first >= parser.depth) {
                folders.removeAt(folders.size - 1)
            }

            if (!url.isNullOrBlank()) {
                if (!url.startsWith("http")) continue
                val name = title?.trim()?.takeIf { it.isNotEmpty() }
                    ?: runCatching { java.net.URL(url).host }.getOrNull()
                    ?: url
                feeds += FeedSource(
                    id = stableId(url),
                    name = name,
                    url = url,
                    folder = folders.lastOrNull()?.second,
                )
            } else if (!title.isNullOrBlank()) {
                folders += parser.depth to title.trim()
            }
        }

        return feeds.distinctBy { it.url }
    }

    /** The same URL always gets the same id, so importing twice does not duplicate anything. */
    fun stableId(url: String): String =
        UUID.nameUUIDFromBytes(url.trim().toByteArray()).toString()

    private fun feedOutline(feed: FeedSource, indent: String): String =
        "$indent<outline type=\"rss\" text=\"${escape(feed.name)}\" title=\"${escape(feed.name)}\"" +
            " xmlUrl=\"${escape(feed.url)}\"/>\n"

    private fun escape(value: String): String = buildString(value.length) {
        value.forEach { character ->
            when (character) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(character)
            }
        }
    }
}
