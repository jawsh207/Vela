/**
 * Checks how a refresh runs: it never stays "loading", shows stories as they arrive, leaves feeds
 * checked moments ago alone, and only asks for what changed when the earlier copy is still kept.
 */
package app.vela.launcher.feed

import app.vela.launcher.data.FeedItem
import app.vela.launcher.data.FeedSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedRefreshTest {

    private val day = 24 * 60 * 60 * 1000L
    private var now = 1_000 * day
    private val a = FeedSource("a", "A", "https://a.example/feed")
    private val b = FeedSource("b", "B", "https://b.example/feed")

    private fun story(id: String, source: FeedSource, ageDays: Int = 0) =
        FeedItem(id, source.id, source.name, id, null, null, null, now - ageDays * day)

    /** Keeps things in memory; a new [FeedStore] on the same one is a restarted launcher. */
    private class MemoryStorage : FeedStorage {
        var items = emptyList<FeedItem>()
        var fetches = emptyMap<String, FeedFetch>()
        var full = false
        override fun read() = items
        override fun write(items: List<FeedItem>): Boolean {
            if (!full) this.items = items
            return !full
        }
        override fun readFetches() = fetches
        override fun writeFetches(fetches: Map<String, FeedFetch>) {
            this.fetches = HashMap(fetches)
        }
    }

    private val storage = MemoryStorage()
    private val asked = java.util.Collections.synchronizedList(mutableListOf<Pair<String, FeedFetch?>>())

    private fun store(answer: suspend (FeedSource) -> FeedAnswer) = FeedStore(
        loader = { source, known ->
            asked += source.id to known
            answer(source)
        },
        cache = storage,
        clock = { now },
    )

    private fun stories(source: FeedSource) =
        FeedAnswer.Stories(listOf(story("${source.id}1", source)), etag = "tag-${source.id}")

    @Test
    fun aCancelledRefreshDoesNotStayLoadingAndKeepsWhatArrived() = runBlocking {
        var stuck = true
        val store = store { if (it == b && stuck) awaitCancellation() else stories(it) }
        val job = launch(start = CoroutineStart.UNDISPATCHED) { store.refresh(listOf(a, b)) }
        withTimeout(5_000) { store.state.first { it.items.isNotEmpty() } }
        job.cancelAndJoin()
        assertFalse(store.state.value.loading)
        assertEquals(listOf("a1"), storage.items.map { it.id })
        assertEquals(setOf("a"), storage.fetches.keys)

        stuck = false
        store.refresh(listOf(a, b))
        assertEquals(setOf("a1", "b1"), store.state.value.items.map { it.id }.toSet())
    }

    @Test
    fun aSlowFeedDoesNotHoldUpTheOthers() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val store = store { if (it == b) gate.await(); stories(it) }
        val job = launch(start = CoroutineStart.UNDISPATCHED) { store.refresh(listOf(a, b)) }
        val early = withTimeout(5_000) { store.state.first { it.items.isNotEmpty() } }
        assertEquals(listOf("a1"), early.items.map { it.id })
        assertTrue(early.loading)
        gate.complete(Unit)
        job.join()
        assertEquals(2, store.state.value.items.size)
        assertFalse(store.state.value.loading)
    }

    @Test
    fun aRestartDoesNotFetchFeedsCheckedMomentsAgo() = runBlocking {
        store(::stories).refresh(listOf(a))
        asked.clear()
        now += 60_000
        store(::stories).refresh(listOf(a, b))
        assertEquals("only the feed just added", listOf("b"), asked.map { it.first })
        asked.clear()
        now += 10 * 60_000
        store(::stories).refresh(listOf(a, b))
        assertEquals(setOf("a", "b"), asked.map { it.first }.toSet())
    }

    @Test
    fun anUnchangedFeedKeepsItsStories() = runBlocking {
        store(::stories).refresh(listOf(a))
        asked.clear()
        now += 60_000
        val store = store { FeedAnswer.Unchanged }
        store.refresh(listOf(a), force = true)
        assertEquals("tag-a", asked.single().second?.etag)
        assertEquals(listOf("a1"), store.state.value.items.map { it.id })
        assertEquals("tag-a", storage.fetches["a"]?.etag)
        assertEquals(now, storage.fetches["a"]?.checkedAt)
    }

    @Test
    fun theWholeFeedIsFetchedWhenTheEarlierCopyIsNoUse() = runBlocking {
        val store = store(::stories)
        store.refresh(listOf(a), keepDays = 7)
        store.refresh(listOf(a), force = true, keepDays = 7)
        assertNotNull(asked.last().second)
        store.refresh(listOf(a), force = true, keepDays = 30)
        assertNull("a longer window wants stories dropped before", asked.last().second)
        store.refresh(listOf(a.copy(url = "https://a.example/new")), force = true, keepDays = 30)
        assertNull("a new address", asked.last().second)
        storage.items = emptyList()
        store(::stories).refresh(listOf(a), force = true, keepDays = 30)
        assertNull("the stories are gone", asked.last().second)
    }

    @Test
    fun recordsAreNotSavedWhenTheStoriesWereNot() = runBlocking {
        storage.full = true
        store(::stories).refresh(listOf(a))
        assertTrue(storage.fetches.isEmpty())
    }

    @Test
    fun aFailedFeedSaysWhyAndKeepsItsStories() = runBlocking {
        store(::stories).refresh(listOf(a))
        val store = store { FeedAnswer.Failed("HTTP 500") }
        store.refresh(listOf(a), force = true)
        assertEquals(mapOf("a" to "HTTP 500"), store.state.value.errors)
        assertEquals(listOf("a1"), store.state.value.items.map { it.id })
        assertEquals("tag-a", storage.fetches["a"]?.etag)
        store(::stories).also { it.refresh(listOf(a), force = true) }
            .let { assertTrue(it.state.value.errors.isEmpty()) }
    }

    @Test
    fun aFeedAddedDuringARefreshIsFetchedAfterIt() = runBlocking {
        val hold = CompletableDeferred<Unit>()
        val store = store {
            if (it == a) hold.await()
            stories(it)
        }
        val first = launch(start = CoroutineStart.UNDISPATCHED) { store.refresh(listOf(a)) }
        val second = launch(start = CoroutineStart.UNDISPATCHED) { store.refresh(listOf(a, b), force = true) }
        hold.complete(Unit)
        withTimeout(5_000) {
            first.join()
            second.join()
        }
        assertEquals(setOf("a1", "b1"), store.state.value.items.map { it.id }.toSet())
        assertEquals("the one just fetched isn't asked again", listOf("a", "b"), asked.map { it.first })
    }

    @Test
    fun aRemovedFeedsStoriesGoEvenWhenNothingIsDue() = runBlocking {
        val store = store(::stories)
        store.refresh(listOf(a, b))
        asked.clear()
        store.refresh(listOf(a.copy(name = "Renamed")))
        assertTrue(asked.isEmpty())
        assertEquals(listOf("Renamed"), store.state.value.items.map { it.sourceName })
        assertEquals(1, storage.items.size)
        assertEquals(setOf("a"), storage.fetches.keys)
    }

    @Test
    fun theFullTextIsFetchedWhenAskedForAndNeverSaved() = runBlocking {
        val full = story("a1", a).copy(content = "<p>All of it</p>")
        val store = store { FeedAnswer.Stories(listOf(full, story("a2", a))) }
        store.refresh(listOf(a))
        val kept = store.state.value.items.first { it.id == "a1" }
        assertNull(kept.content)
        assertNull(storage.items.first { it.id == "a1" }.content)
        assertEquals("<p>All of it</p>", store.fullText(a, kept))
        assertNull(asked.last().second)
        assertNull("no text given", store.fullText(a, story("a2", a)))
        assertNull("not listed any more", store.fullText(a, story("gone", a)))
    }

    @Test
    fun theFullTextIsFoundForAStoryGivenAnotherId() = runBlocking {
        val store = store { FeedAnswer.Stories(listOf(story("7", it).copy(title = it.name, content = "Text of ${it.name}"))) }
        store.refresh(listOf(a))
        store.refresh(listOf(a, b))
        assertEquals(setOf("7", "b:7"), store.state.value.items.map { it.id }.toSet())
        assertEquals("Text of B", store.fullText(b, store.state.value.items.first { it.id == "b:7" }))
    }

    @Test
    fun theLastFeedRemovedTakesItsStoriesForGood() = runBlocking {
        store(::stories).refresh(listOf(a, b))
        store(::stories).refresh(emptyList(), keep = setOf("b1"))
        assertEquals("not back after a restart", listOf("b1"), storage.items.map { it.id })
    }

    @Test
    fun starredStoriesComeBackFromABackup() = runBlocking {
        store(::stories).refresh(listOf(a))
        val kept = store(::stories).stories(setOf("a1"))
        assertEquals(listOf("a1"), kept.map { it.id })
        val old = story("old", b, ageDays = 400)
        val store = store(::stories)
        store.restore(kept + old)
        assertEquals("once each", listOf("a1", "old"), storage.items.map { it.id })
        store.refresh(listOf(a), force = true, keep = setOf("old"))
        assertEquals(listOf("a1", "old"), store.state.value.items.map { it.id })
    }

    @Test
    fun savedStoriesAreReadBackTheSame() {
        val full = FeedItem("i", "a", "A", "Title", "https://a.example/i", "Words", "https://a.example/i.jpg", now)
        val bare = FeedItem("j", "a", "A", "Bare", null, null, null, null)
        assertEquals(listOf(full, bare), storiesFromJson(storiesToJson(listOf(full, bare))))
    }
}
