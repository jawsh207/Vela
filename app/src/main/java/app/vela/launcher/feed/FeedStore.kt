/**
 * Fetching feeds and keeping the articles: what each refresh adds, what the keep-articles window
 * and starred stories keep, per-feed errors, and which feeds need asking again.
 */
package app.vela.launcher.feed

import kotlinx.coroutines.sync.withLock
import app.vela.launcher.data.FeedItem
import app.vela.launcher.data.FeedSource
import app.vela.launcher.data.FeedState
import app.vela.launcher.util.Http
import app.vela.launcher.util.readAtMost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection

/**
 * What Vela remembers about the last time it asked for one feed, so the next refresh can skip a
 * feed checked moments ago and can ask the server only for what changed since.
 */
data class FeedFetch(
    /** The address asked; after a change of address the rest no longer applies. */
    val url: String,
    /** When the feed was last asked for, whether or not that worked. */
    val checkedAt: Long,
    /** The server's own marks for the copy it last sent, handed back to it on the next request. */
    val etag: String? = null,
    val lastModified: String? = null,
    /** The "keep articles" window when that copy was read (0 keeps everything). */
    val keepDays: Int = 0,
    /** Why the last attempt failed; null when it worked. */
    val error: String? = null,
)

/** A server's answer for one feed. */
sealed interface FeedAnswer {
    /** The feed's current stories, with the marks to hand back next time. */
    data class Stories(
        val items: List<FeedItem>,
        val etag: String? = null,
        val lastModified: String? = null,
    ) : FeedAnswer

    /** Nothing changed since the copy Vela already has, so nothing was downloaded. */
    data object Unchanged : FeedAnswer

    /** The feed couldn't be had, and why. */
    data class Failed(val reason: String) : FeedAnswer
}

/** Gets one feed; [FeedLoader] does it over HTTP, and tests stand in for it. */
fun interface FeedSourceLoader {
    /** Asks for [source]; with [known], only if it changed since that fetch. */
    suspend fun load(source: FeedSource, known: FeedFetch?): FeedAnswer
}

/** Where the articles and fetch records are kept; [FeedCache] keeps them in files. */
interface FeedStorage {
    fun read(): List<FeedItem>

    /** Saves the articles; false when that failed and the earlier copy is still in place. */
    fun write(items: List<FeedItem>): Boolean

    /** The last fetch of each feed, by the feed's id. */
    fun readFetches(): Map<String, FeedFetch>

    fun writeFetches(fetches: Map<String, FeedFetch>)
}

/** Fetches one feed over HTTP with sane timeouts and a polite user agent. */
class FeedLoader : FeedSourceLoader {

    override suspend fun load(source: FeedSource, known: FeedFetch?): FeedAnswer =
        withContext(Dispatchers.IO) {
            runCatching {
                val connection = Http.open(source.url) {
                    connectTimeout = 15_000
                    readTimeout = 15_000
                    // Asked for to hear what is new, which a kept copy can't say.
                    useCaches = false
                    setRequestProperty("User-Agent", Http.USER_AGENT)
                    setRequestProperty(
                        "Accept",
                        "application/atom+xml, application/rss+xml, application/feed+json, " +
                            "application/xml;q=0.9, */*;q=0.8",
                    )
                    // With these a server can answer "not modified" instead of sending it all again.
                    known?.etag?.let { setRequestProperty("If-None-Match", it) }
                    known?.lastModified?.let { setRequestProperty("If-Modified-Since", it) }
                }
                try {
                    val code = connection.responseCode
                    if (known != null && code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                        return@runCatching FeedAnswer.Unchanged
                    }
                    if (code !in 200..299) error("HTTP $code")
                    val contentType = connection.contentType
                    val body = connection.inputStream.use { it.readAtMost(MAX_BODY_BYTES) }
                    FeedAnswer.Stories(
                        items = parse(source, contentType, body),
                        etag = connection.getHeaderField("ETag"),
                        lastModified = connection.getHeaderField("Last-Modified"),
                    )
                } finally {
                    connection.disconnect()
                }
            }.getOrElse { FeedAnswer.Failed(it.message ?: "Could not load this feed") }
        }

    /** JSON Feed is recognised by its content type, or by a JSON document where XML was expected. */
    private fun parse(source: FeedSource, contentType: String?, body: ByteArray): List<FeedItem> {
        val start = body.decodeToString(0, minOf(body.size, 64)).trimStart { it.isWhitespace() || it == '\uFEFF' }
        val json = contentType?.contains("json", ignoreCase = true) == true || start.startsWith("{")
        return if (json) {
            FeedParser.parseJson(source, body.decodeToString().removePrefix("\uFEFF").trimStart())
        } else {
            FeedParser.parse(source, ByteArrayInputStream(body))
        }
    }

    private companion object {
        /** Room for feeds that carry years of whole articles; what is past it is left out. */
        const val MAX_BODY_BYTES = 8 * 1024 * 1024
    }
}

/**
 * Aggregates every configured source into one chronologically sorted list, keeping per-source
 * errors so the reader can say which feed failed instead of silently showing less.
 */
class FeedStore(
    private val loader: FeedSourceLoader,
    private val cache: FeedStorage,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** Held while a refresh runs, so the panel and the background job never refresh at once. */
    private val refreshing = Mutex()

    /** The articles as last read from or written to [cache], to tell whether they need saving. */
    private var onDisk: List<FeedItem>? = null

    private val _state = MutableStateFlow(FeedState())
    val state: StateFlow<FeedState> = _state.asStateFlow()

    /**
     * Fills the panel from the last saved fetch, before any network request is made. Starred
     * articles in [keep] stay whatever their age.
     */
    suspend fun loadCached(keepDays: Int = 30, keep: Set<String> = emptySet()) {
        if (_state.value.items.isNotEmpty()) return
        val cached = withContext(Dispatchers.IO) { cache.read() }
            .retained(keepDays, keep)
        _state.update { if (it.items.isEmpty()) it.copy(items = cached) else it }
    }

    /** The kept stories with these [ids], for a backup: their website may not list them any more. */
    suspend fun stories(ids: Set<String>): List<FeedItem> = withContext(Dispatchers.IO) {
        _state.value.items.ifEmpty { cache.read() }.filter { it.id in ids }
    }

    /** Adds [stories] from a backup to the ones kept here. */
    suspend fun restore(stories: List<FeedItem>) {
        if (stories.isEmpty()) return
        change { items -> (items + stories).distinctBy { it.id }.sortedByDescending { it.publishedAt ?: 0L } }
    }

    /** Applies [change] to the kept stories and saves them, never in the middle of a refresh. */
    private suspend fun change(change: (List<FeedItem>) -> List<FeedItem>) = refreshing.withLock {
        withContext(Dispatchers.IO) {
            val saved = cache.read()
            val items = change(_state.value.items.ifEmpty { saved })
            if (items == saved || cache.write(items)) onDisk = items
            _state.update { it.copy(items = items) }
        }
    }

    /**
     * Asks every source for news and adds what is new to the articles already kept, showing each
     * feed's stories as soon as they arrive so one slow server doesn't hold up the others.
     *
     * Without [force], feeds checked in the last few minutes are left alone, even if the launcher
     * was restarted since. A feed only lists its latest few dozen stories, so the result is merged
     * with what was kept before rather than replacing it: otherwise the "keep articles" window
     * could never reach past what the feed happens to list today. Articles go once they are older
     * than [keepDays] or their feed has been removed, except the starred ones in [keep], which stay
     * until unstarred.
     *
     * However it ends, cancelled by Android included, what has arrived is saved and the loading
     * mark is cleared: left set, it would stop every later refresh until the app restarted.
     */
    suspend fun refresh(
        sources: List<FeedSource>,
        force: Boolean = false,
        keepDays: Int = 30,
        keep: Set<String> = emptySet(),
    ) {
        if (sources.isEmpty()) {
            change { items -> items.filter { it.id in keep } }
            _state.update { FeedState(items = it.items) }
            return
        }
        // One is running already: this waits for it, then fetches only what it didn't, which is a
        // feed added since it began.
        val waited = !refreshing.tryLock()
        if (waited) refreshing.lock()
        try {
            withContext(Dispatchers.Default) { refreshLocked(sources, force && !waited, keepDays, keep) }
        } finally {
            refreshing.unlock()
        }
    }

    private suspend fun refreshLocked(
        sources: List<FeedSource>,
        force: Boolean,
        keepDays: Int,
        keep: Set<String>,
    ) {
        val now = clock()
        val saved = withContext(Dispatchers.IO) { cache.readFetches() }
        val earlier = _state.value.items.ifEmpty {
            withContext(Dispatchers.IO) { cache.read() }.also { onDisk = it }
        }
        val names = sources.associate { it.id to it.name }
        // A removed feed's record goes, and so does one for an address since changed.
        val fetches = HashMap<String, FeedFetch>()
        sources.forEach { source ->
            saved[source.id]?.takeIf { it.url == source.url }?.let { fetches[source.id] = it }
        }
        val due = sources.filter { force || fetches[it.id].isStale(now) }
        val withStories = earlier.mapTo(HashSet()) { it.sourceId }

        var items = mergeArticles(emptyList(), earlier, names.keys, keepDays, keep, now).named(names)
        _state.update { it.copy(items = items, loading = due.isNotEmpty(), errors = fetches.errors()) }
        try {
            coroutineScope {
                val answers = Channel<Pair<FeedSource, FeedAnswer>>(Channel.UNLIMITED)
                due.forEach { source ->
                    val known = fetches[source.id]
                        ?.takeIf { source.id in withStories && it.covers(keepDays) }
                    launch { answers.send(source to loader.load(source, known)) }
                }
                repeat(due.size) {
                    val (source, answer) = answers.receive()
                    val before = fetches[source.id]
                    fetches[source.id] = when (answer) {
                        is FeedAnswer.Stories -> {
                            // The full text would swell the saved stories; see [fullText].
                            val stories = withOwnIds(answer.items.map { it.copy(content = null) }, items)
                            items = mergeArticles(stories, items, names.keys, keepDays, keep, now).named(names)
                            FeedFetch(source.url, now, answer.etag, answer.lastModified, keepDays)
                        }
                        FeedAnswer.Unchanged ->
                            before?.copy(checkedAt = now, error = null) ?: FeedFetch(source.url, now)
                        is FeedAnswer.Failed ->
                            (before ?: FeedFetch(source.url, now)).copy(checkedAt = now, error = answer.reason)
                    }
                    _state.update { it.copy(items = items, errors = fetches.errors()) }
                }
            }
        } finally {
            _state.update {
                it.copy(loading = false, lastRefreshedAt = if (due.isEmpty()) it.lastRefreshedAt else now)
            }
            withContext(NonCancellable + Dispatchers.IO) {
                // The records only count if the stories they stand for were saved: otherwise the
                // server would answer "nothing new" about stories that are gone.
                if (items != onDisk && cache.write(items)) onDisk = items
                if (items == onDisk && fetches != saved) cache.writeFetches(fetches)
            }
        }
    }

    /**
     * The whole text [source] gives for [item], as HTML, for when its web page can't be read. It
     * isn't kept with the story, since most stories never need it, so the feed is asked again; null
     * when the feed can't be reached, no longer lists the story or gives no text.
     */
    suspend fun fullText(source: FeedSource, item: FeedItem): String? {
        val answer = loader.load(source, known = null) as? FeedAnswer.Stories
        return answer?.items?.firstOrNull { it.id == item.id || ownId(it) == item.id }?.content?.takeIf { it.isNotBlank() }
    }

    /** Due when never asked, asked a while ago, or asked "later" than now (the clock was changed). */
    private fun FeedFetch?.isStale(now: Long): Boolean =
        this == null || now - checkedAt !in 0 until STALE_AFTER_MS

    /**
     * Whether everything the server last sent that a [keepDays] window wants was kept. After the
     * window grows it wasn't, so the whole feed is fetched again.
     */
    private fun FeedFetch.covers(keepDays: Int): Boolean =
        this.keepDays == 0 || (keepDays != 0 && this.keepDays >= keepDays)

    private fun Map<String, FeedFetch>.errors(): Map<String, String> =
        entries.mapNotNull { (id, fetch) -> fetch.error?.let { id to it } }.toMap()

    /** Stories carry their feed's name; a renamed feed's kept stories take the new one. */
    private fun List<FeedItem>.named(names: Map<String, String>): List<FeedItem> = map { item ->
        val name = names[item.sourceId]
        if (name == null || name == item.sourceName) item else item.copy(sourceName = name)
    }

    private companion object {
        const val STALE_AFTER_MS = 5 * 60 * 1000L
    }
}

/** The id a story gets when another feed's story already has the one it came with. */
private fun ownId(item: FeedItem): String = "${item.sourceId}:${item.id}"

/**
 * One feed's [fresh] stories, with another id for those whose own is taken by a different story of
 * another feed among the [earlier] ones. Some feeds just number their stories, so two feeds can both
 * have a "123", and one would hide the other.
 *
 * Most ids are left as they are: read and starred marks go by them, and the same story in two feeds
 * of one site has the same id in both and should show once. An id with a colon in it (a web address,
 * a `tag:` or a `urn:`) is one of a kind by design. A story keeps the id it was once given, also when
 * the other story is gone.
 */
internal fun withOwnIds(fresh: List<FeedItem>, earlier: List<FeedItem>): List<FeedItem> {
    val known = earlier.associateBy { it.id }
    return fresh.map { story ->
        val other = known[story.id]
        val taken = other != null && other.sourceId != story.sourceId && ':' !in story.id &&
            if (other.link != null && story.link != null) other.link != story.link else other.title != story.title
        if (taken || known[ownId(story)]?.sourceId == story.sourceId) story.copy(id = ownId(story)) else story
    }
}

/** At most this many unstarred articles are kept, enough for a year of a few quiet feeds. */
internal const val MAX_KEPT_ARTICLES = 1000

/**
 * The articles the feed keeps after a refresh: [fresh] ones first (a story fetched again replaces
 * its older copy), then the [earlier] ones still wanted, newest first. Starred articles ([keep])
 * always stay; the others go when older than [keepDays] (0 keeps everything), when their feed is no
 * longer in [sourceIds], or past [MAX_KEPT_ARTICLES].
 */
internal fun mergeArticles(
    fresh: List<FeedItem>,
    earlier: List<FeedItem>,
    sourceIds: Set<String>,
    keepDays: Int,
    keep: Set<String>,
    now: Long = System.currentTimeMillis(),
): List<FeedItem> {
    val all = (fresh + earlier.filter { it.sourceId in sourceIds || it.id in keep })
        .distinctBy { it.id }
        .sortedWith(compareByDescending { it.publishedAt ?: 0L })
    var unstarred = 0
    return all.retained(keepDays, keep, now).filter { item ->
        item.id in keep || unstarred++ < MAX_KEPT_ARTICLES
    }
}

/** Loom's "keep articles": anything older than the chosen window goes, unless it is in [keep]. */
internal fun List<FeedItem>.retained(
    keepDays: Int,
    keep: Set<String> = emptySet(),
    now: Long = System.currentTimeMillis(),
): List<FeedItem> {
    if (keepDays <= 0) return this
    val cutoff = now - keepDays * 24 * 60 * 60 * 1000L
    return filter { item -> item.id in keep || item.publishedAt == null || item.publishedAt >= cutoff }
}
