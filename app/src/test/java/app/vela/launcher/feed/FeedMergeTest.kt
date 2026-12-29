/**
 * Checks how the feed keeps articles between refreshes: stories stay after their feed stops
 * listing them, for as long as the "keep articles" window says, and starred ones stay for good.
 */
package app.vela.launcher.feed

import app.vela.launcher.data.FeedItem
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedMergeTest {

    private val day = 24 * 60 * 60 * 1000L
    private val now = 1_000 * day

    private fun story(id: String, ageDays: Int, source: String = "s1", title: String = id) = FeedItem(
        id = id,
        sourceId = source,
        sourceName = source,
        title = title,
        link = null,
        summary = null,
        imageUrl = null,
        publishedAt = now - ageDays * day,
    )

    @Test
    fun storiesTheFeedNoLongerListsAreKept() {
        val earlier = listOf(story("old", ageDays = 10))
        val fresh = listOf(story("new", ageDays = 0))
        val kept = mergeArticles(fresh, earlier, setOf("s1"), keepDays = 30, keep = emptySet(), now = now)
        assertEquals(listOf("new", "old"), kept.map { it.id })
    }

    @Test
    fun aFreshCopyReplacesTheOldOne() {
        val earlier = listOf(story("a", ageDays = 1, title = "Old title"))
        val fresh = listOf(story("a", ageDays = 1, title = "New title"))
        val kept = mergeArticles(fresh, earlier, setOf("s1"), keepDays = 30, keep = emptySet(), now = now)
        assertEquals(listOf("New title"), kept.map { it.title })
    }

    @Test
    fun storiesPastTheWindowGoUnlessStarred() {
        val earlier = listOf(story("stale", ageDays = 40), story("starred", ageDays = 400))
        val kept = mergeArticles(emptyList(), earlier, setOf("s1"), keepDays = 30, keep = setOf("starred"), now = now)
        assertEquals(listOf("starred"), kept.map { it.id })
    }

    @Test
    fun aRemovedFeedTakesItsStoriesExceptStarredOnes() {
        val earlier = listOf(story("gone", 1, source = "s2"), story("saved", 1, source = "s2"))
        val kept = mergeArticles(emptyList(), earlier, setOf("s1"), keepDays = 30, keep = setOf("saved"), now = now)
        assertEquals(listOf("saved"), kept.map { it.id })
    }

    @Test
    fun theCapNeverDropsStarredStories() {
        val many = (0 until MAX_KEPT_ARTICLES + 5).map { story("n$it", ageDays = 0) }
        val starredOld = story("star", ageDays = 2)
        val kept = mergeArticles(many, listOf(starredOld), setOf("s1"), keepDays = 0, keep = setOf("star"), now = now)
        assertEquals(MAX_KEPT_ARTICLES + 1, kept.size)
        assertEquals("star", kept.last().id)
    }

    private fun linked(id: String, source: String, link: String) = story(id, 0, source).copy(link = link)

    @Test
    fun twoFeedsThatNumberTheirStoriesDoNotHideEachOther() {
        val first = linked("123", "s1", "https://one.example/123")
        val second = linked("123", "s2", "https://two.example/123")
        val fresh = withOwnIds(listOf(second), listOf(first))
        assertEquals(listOf("s2:123"), fresh.map { it.id })
        assertEquals(2, mergeArticles(fresh, listOf(first), setOf("s1", "s2"), 30, emptySet(), now).size)
        assertEquals("the same after the next refresh", fresh, withOwnIds(listOf(second), listOf(first) + fresh))
        assertEquals("and once the other story is gone", fresh, withOwnIds(listOf(second), fresh))
        assertEquals("the first keeps its own", listOf(first), withOwnIds(listOf(first), listOf(first) + fresh))
    }

    @Test
    fun aStoryInTwoFeedsOfOneSiteKeepsItsId() {
        val news = linked("123", "s1", "https://one.example/a")
        val sport = linked("123", "s2", "https://one.example/a")
        assertEquals(listOf("123"), withOwnIds(listOf(sport), listOf(news)).map { it.id })
        val address = "https://one.example/?p=1"
        val tracked = linked(address, "s2", "https://one.example/a?from=sport")
        assertEquals(listOf(address), withOwnIds(listOf(tracked), listOf(linked(address, "s1", "https://one.example/a"))).map { it.id })
    }
}
