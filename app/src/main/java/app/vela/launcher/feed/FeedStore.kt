/**
 * Fetching feeds and keeping the articles: what each refresh adds, what the keep-articles window
 * and starred stories keep, and per-feed errors.
 */
package app.vela.launcher.feed

import app.vela.launcher.data.FeedItem
import app.vela.launcher.data.FeedSource
import app.vela.launcher.data.FeedState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Fetches one feed over HTTP with sane timeouts and a polite user agent. */
class FeedLoader {

    suspend fun load(source: FeedSource): Result<List<FeedItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(source.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Vela/0.4 (Android launcher feed reader)")
                setRequestProperty(
                    "Accept",
                    "application/atom+xml, application/rss+xml, application/feed+json, " +
                        "application/xml;q=0.9, */*;q=0.8",
                )
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) error("HTTP $code")
                val contentType = connection.contentType
                val body = connection.inputStream.use { it.readLimited(MAX_BODY_BYTES) }
                parse(source, contentType, body)
            } finally {
                connection.disconnect()
            }
        }
    }

    /** JSON Feed is recognised by its content type, or by a JSON document where XML was expected. */
    private fun parse(source: FeedSource, contentType: String?, body: ByteArray): List<FeedItem> {
        val head = body.toString(Charsets.UTF_8).trimStart()
        val json = contentType?.contains("json", ignoreCase = true) == true ||
            head.startsWith("{")
        return if (json) {
            FeedParser.parseJson(source, head)
        } else {
            FeedParser.parse(source, ByteArrayInputStream(body))
        }
    }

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

    private companion object {
        const val MAX_BODY_BYTES = 2 * 1024 * 1024
    }
}

/**
 * Aggregates every configured source into one chronologically sorted list, keeping per-source
 * errors so the reader can say which feed failed instead of silently showing less.
 */
class FeedStore(
    private val loader: FeedLoader,
    private val cache: FeedCache,
) {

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
        if (cached.isNotEmpty() && _state.value.items.isEmpty()) {
            _state.value = _state.value.copy(items = cached)
        }
    }

    /**
     * Fetches every source and adds what is new to the articles already kept.
     *
     * A feed only lists its latest few dozen stories, so the result is merged with what was kept
     * before rather than replacing it: otherwise the "keep articles" window could never reach past
     * what the feed happens to list today. Articles go once they are older than [keepDays] or their
     * feed has been removed, except the starred ones in [keep], which stay until unstarred.
     */
    suspend fun refresh(
        sources: List<FeedSource>,
        force: Boolean = false,
        keepDays: Int = 30,
        keep: Set<String> = emptySet(),
    ) {
        val current = _state.value
        if (sources.isEmpty()) {
            _state.value = FeedState(
                items = current.items.filter { it.id in keep },
                loading = false,
                lastRefreshedAt = 0L,
            )
            return
        }
        if (current.loading) return
        if (!force && current.items.isNotEmpty() &&
            System.currentTimeMillis() - current.lastRefreshedAt < STALE_AFTER_MS
        ) {
            return
        }

        _state.value = current.copy(loading = true)
        val results = coroutineScope {
            sources.map { source -> async { source to loader.load(source) } }.awaitAll()
        }

        val fresh = ArrayList<FeedItem>(96)
        val errors = HashMap<String, String>(2)
        results.forEach { (source, result) ->
            result.onSuccess(fresh::addAll)
            result.onFailure { error -> errors[source.id] = error.message ?: "Could not load this feed" }
        }

        val earlier = current.items.ifEmpty { withContext(Dispatchers.IO) { cache.read() } }
        val sourceIds = sources.mapTo(HashSet()) { it.id }
        val kept = mergeArticles(fresh, earlier, sourceIds, keepDays, keep)
        _state.value = FeedState(
            items = kept,
            loading = false,
            lastRefreshedAt = System.currentTimeMillis(),
            errors = errors,
        )
        withContext(Dispatchers.IO) { cache.write(kept) }
    }

    private companion object {
        const val STALE_AFTER_MS = 5 * 60 * 1000L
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
