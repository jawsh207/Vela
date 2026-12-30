/**
 * The feed's articles saved on the phone, so the panel has them before the network answers, with a
 * record of when each feed was last asked.
 */
package app.vela.launcher.feed

import android.content.Context
import app.vela.launcher.data.FeedItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The last fetched articles, kept on disk so the feed has something to show before the network
 * answers and after a background refresh. Only the fields the panel renders are stored.
 *
 * When each feed was last asked, and the server's marks for that copy, sit in a small file of their
 * own, so a refresh that finds nothing new doesn't rewrite the articles.
 */
class FeedCache(context: Context) : FeedStorage {

    private val file = File(context.filesDir, FILE_NAME)
    private val fetchesFile = File(context.filesDir, FETCHES_FILE_NAME)

    override fun read(): List<FeedItem> = runCatching {
        if (file.exists()) storiesFromJson(JSONArray(file.readText())) else emptyList()
    }.getOrDefault(emptyList())

    override fun write(items: List<FeedItem>): Boolean =
        runCatching { file.replaceWith(storiesToJson(items).toString()) }.getOrDefault(false)

    override fun readFetches(): Map<String, FeedFetch> = runCatching {
        OLD_FETCHES.forEach { name -> File(file.parentFile, name).delete() }
        if (!fetchesFile.exists()) return emptyMap()
        val root = JSONObject(fetchesFile.readText())
        buildMap {
            root.keys().forEach { id ->
                val obj = root.optJSONObject(id) ?: return@forEach
                put(
                    id,
                    FeedFetch(
                        url = obj.optString("url"),
                        checkedAt = obj.optLong("checkedAt"),
                        etag = obj.optString("etag").takeIf { it.isNotBlank() },
                        lastModified = obj.optString("lastModified").takeIf { it.isNotBlank() },
                        keepDays = obj.optInt("keepDays"),
                        error = obj.optString("error").takeIf { it.isNotBlank() },
                    ),
                )
            }
        }
    }.getOrDefault(emptyMap())

    override fun writeFetches(fetches: Map<String, FeedFetch>) {
        runCatching {
            val root = JSONObject()
            fetches.forEach { (id, fetch) ->
                root.put(
                    id,
                    JSONObject().apply {
                        put("url", fetch.url)
                        put("checkedAt", fetch.checkedAt)
                        fetch.etag?.let { put("etag", it) }
                        fetch.lastModified?.let { put("lastModified", it) }
                        put("keepDays", fetch.keepDays)
                        fetch.error?.let { put("error", it) }
                    },
                )
            }
            fetchesFile.replaceWith(root.toString())
        }
    }

    /**
     * Written beside the file and then swapped in, so a crash or a full disk mid-write leaves the
     * previous copy intact instead of half a file. False when the swap failed.
     */
    private fun File.replaceWith(text: String): Boolean {
        val partial = File(parentFile, "$name.tmp")
        partial.writeText(text)
        return partial.renameTo(this).also { swapped -> if (!swapped) partial.delete() }
    }

    private companion object {
        const val FILE_NAME = "feed-cache.json"

        /**
         * Given a new name when feeds are read in a new way. Without its records every feed is then
         * fetched whole once more, so stories already kept are read again too.
         */
        const val FETCHES_FILE_NAME = "feed-fetches-2.json"
        val OLD_FETCHES = listOf("feed-fetches.json")
    }
}

/** Stories as they are saved, on the phone and in a backup: what the list shows, without the full text. */
internal fun storiesToJson(items: List<FeedItem>): JSONArray {
    val array = JSONArray()
    items.forEach { item ->
        array.put(
            JSONObject().apply {
                put("id", item.id)
                put("sourceId", item.sourceId)
                put("sourceName", item.sourceName)
                put("title", item.title)
                item.link?.let { put("link", it) }
                item.summary?.let { put("summary", it) }
                item.imageUrl?.let { put("imageUrl", it) }
                item.publishedAt?.let { put("publishedAt", it) }
            },
        )
    }
    return array
}

/** Reads back what [storiesToJson] wrote; anything without a title or an id is passed over. */
internal fun storiesFromJson(array: JSONArray): List<FeedItem> = buildList(array.length()) {
    for (index in 0 until array.length()) {
        val obj = array.optJSONObject(index) ?: continue
        val id = obj.optString("id")
        val title = obj.optString("title")
        if (id.isBlank() || title.isBlank()) continue
        add(
            FeedItem(
                id = id,
                sourceId = obj.optString("sourceId"),
                sourceName = obj.optString("sourceName"),
                title = title,
                link = obj.optString("link").takeIf { it.isNotBlank() },
                summary = obj.optString("summary").takeIf { it.isNotBlank() },
                imageUrl = obj.optString("imageUrl").takeIf { it.isNotBlank() },
                publishedAt = obj.optLong("publishedAt").takeIf { it > 0L },
            ),
        )
    }
}
