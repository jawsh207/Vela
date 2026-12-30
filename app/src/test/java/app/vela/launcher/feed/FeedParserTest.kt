/** Checks what is taken from feeds of each kind: titles, summaries, pictures, dates and text. */
package app.vela.launcher.feed

import app.vela.launcher.data.FeedItem
import app.vela.launcher.data.FeedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.kxml2.io.KXmlParser

class FeedParserTest {

    private val source = FeedSource("s", "Site", "https://s.example/feed")

    private fun rss(item: String): FeedItem = FeedParser.parse(
        source,
        """<?xml version="1.0"?>
        <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/" xmlns:content="http://purl.org/rss/1.0/modules/content/">
        <channel><title>Site</title><item>$item</item></channel></rss>""".byteInputStream(),
        KXmlParser(),
    ).single()

    @Test
    fun anOrdinaryStory() {
        val story = rss(
            """<title>Hello</title><link>https://s.example/1</link><guid>g1</guid>
            <pubDate>Wed, 23 Dec 2026 18:00:00 GMT</pubDate><description>&lt;p&gt;Some &lt;b&gt;words&lt;/b&gt;&lt;/p&gt;</description>""",
        )
        assertEquals("g1", story.id)
        assertEquals("Hello", story.title)
        assertEquals("https://s.example/1", story.link)
        assertEquals("Some words", story.summary)
        assertEquals(1_798_048_800_000L, story.publishedAt)
    }

    @Test
    fun aPictureInMediaContent() {
        val story = rss(
            """<title>T</title><media:content url="https://s.example/p.jpg" medium="image">
            <media:title>Picture title</media:title><media:description>Photo by someone</media:description>
            <media:credit>Someone</media:credit></media:content><description>The story</description>""",
        )
        assertEquals("https://s.example/p.jpg", story.imageUrl)
        assertEquals("T", story.title)
        assertEquals("the picture's words aren't the story's", "The story", story.summary)
    }

    @Test
    fun aVideoIsNotAPicture() {
        val story = rss(
            """<title>T</title><media:group><media:content url="https://s.example/v.mp4" type="video/mp4"/>
            <media:thumbnail url="https://s.example/t.jpg"/><media:description>About the video</media:description></media:group>""",
        )
        assertEquals("https://s.example/t.jpg", story.imageUrl)
        assertEquals("with nothing else, the media's words are used", "About the video", story.summary)
        assertNull(rss("""<title>T</title><media:content url="https://s.example/v.mp4?x=1"/>""").imageUrl)
    }

    @Test
    fun aPictureInTheText() {
        val story = rss("""<title>T</title><content:encoded><![CDATA[<p>Hi</p><img class="a" src="https://s.example/i.png">]]></content:encoded>""")
        assertEquals("https://s.example/i.png", story.imageUrl)
    }

    @Test
    fun codesBecomeWhatTheyStandFor() {
        val story = rss(
            """<title><![CDATA[It&#8217;s <em>here</em>]]></title>
            <description><![CDATA[<p>Caf&eacute;&nbsp;&#8211; more [&#8230;]</p>]]></description>""",
        )
        assertEquals("It\u2019s here", story.title)
        assertEquals("Caf\u00e9 \u2013 more [\u2026]", story.summary)
    }

    @Test
    fun aTitleCanHaveAngleBrackets() {
        assertEquals("Using List<String> well", FeedParser.plainTitle("Using List<String> well"))
        assertEquals("Fish & chips", FeedParser.plainTitle("Fish &amp; chips"))
    }

    @Test
    fun atom() {
        val story = FeedParser.parse(
            source,
            """<feed xmlns="http://www.w3.org/2005/Atom"><title>Site</title><entry><title>One</title><id>x</id>
            <link rel="self" href="https://s.example/self"/><link rel="alternate" href="https://s.example/one"/>
            <published>2026-12-23T18:00:00Z</published><summary>Short</summary>
            <content type="html">&lt;p&gt;The whole of it&lt;/p&gt;</content></entry></feed>""".byteInputStream(),
            KXmlParser(),
        ).single()
        assertEquals("https://s.example/one", story.link)
        assertEquals("Short", story.summary)
        assertEquals("<p>The whole of it</p>", story.content)
        assertEquals(1_798_048_800_000L, story.publishedAt)
    }

    @Test
    fun aStoryIsDatedByWhenItCameOutNotWhenItWasEdited() {
        fun atomEntry(dates: String) = FeedParser.parse(
            source,
            """<feed xmlns="http://www.w3.org/2005/Atom"><entry><title>One</title><id>x</id>$dates</entry></feed>""".byteInputStream(),
            KXmlParser(),
        ).single().publishedAt
        val updated = "<updated>2026-12-24T18:00:00Z</updated>"
        assertEquals(1_798_048_800_000L, atomEntry("$updated<published>2026-12-23T18:00:00Z</published>"))
        assertEquals(1_798_048_800_000L + 86_400_000L, atomEntry(updated))
    }

    @Test
    fun jsonFeed() {
        val story = FeedParser.parseJson(
            source,
            """{"items":[{"id":"j","url":"https://s.example/j","title":"Caf&eacute;","content_html":"<p>Text</p>",
            "image":"https://s.example/j.jpg","date_published":"2026-12-23T18:00:00Z"}]}""",
        ).single()
        assertEquals("Caf\u00e9", story.title)
        assertEquals("Text", story.summary)
        assertEquals("https://s.example/j.jpg", story.imageUrl)
    }

    @Test
    fun aVeryLongFieldDoesNotUpsetTheNext() {
        val story = rss("<title>T</title><description>${"word ".repeat(60_000)}</description><link>https://s.example/1</link>")
        assertEquals("https://s.example/1", story.link)
    }

    private fun parse(text: String) = FeedParser.parse(source, text.byteInputStream(), KXmlParser())

    @Test
    fun aFeedCutOffInTheMiddleKeepsTheStoriesBefore() {
        val whole = """<rss><channel><item><title>One</title></item><item><title>Two</title>
            <description>The rest of this one is miss"""
        assertEquals(listOf("One"), parse(whole).map { it.title })
        val broken = "<rss><channel><item><title>One</title></item><item><title>Two</oops></item></channel></rss>"
        assertEquals(listOf("One"), parse(broken).map { it.title })
    }
}
