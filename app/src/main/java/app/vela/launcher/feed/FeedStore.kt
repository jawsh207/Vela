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

    /** Fills the panel from the last saved fetch, before any network request is made. */
    suspend fun loadCached(keepDays: Int = 30) {
        if (_state.value.items.isNotEmpty()) return
        val cached = withContext(Dispatchers.IO) { cache.read() }
            .retained(keepDays)
        if (cached.isNotEmpty() && _state.value.items.isEmpty()) {
            _state.value = _state.value.copy(items = cached)
        }
    }

    suspend fun refresh(
        sources: List<FeedSource>,
        force: Boolean = false,
        keepDays: Int = 30,
    ) {
        val current = _state.value
        if (sources.isEmpty()) {
            _state.value = FeedState(items = emptyList(), loading = false, lastRefreshedAt = 0L)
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

        val items = ArrayList<FeedItem>(96)
        val errors = HashMap<String, String>(2)
        results.forEach { (source, result) ->
            result.onSuccess(items::addAll)
            result.onFailure { error -> errors[source.id] = error.message ?: "Could not load this feed" }
        }

        val sorted = items
            .distinctBy { it.id }
            .sortedWith(compareByDescending { it.publishedAt ?: 0L })

        val kept = sorted.retained(keepDays).take(MAX_ITEMS)
        _state.value = FeedState(
            items = kept,
            loading = false,
            lastRefreshedAt = System.currentTimeMillis(),
            errors = errors,
        )
        withContext(Dispatchers.IO) { cache.write(kept) }
    }

    /** Loom's "keep articles": anything older than the chosen window is dropped. */
    private fun List<FeedItem>.retained(keepDays: Int): List<FeedItem> {
        if (keepDays <= 0) return this
        val cutoff = System.currentTimeMillis() - keepDays * 24 * 60 * 60 * 1000L
        return filter { item -> item.publishedAt == null || item.publishedAt >= cutoff }
    }

    private companion object {
        const val STALE_AFTER_MS = 5 * 60 * 1000L
        const val MAX_ITEMS = 120
    }
}
