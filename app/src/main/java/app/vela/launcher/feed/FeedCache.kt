/**
 * The feed's articles saved on the phone, so the panel has them before the network answers.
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
 */
class FeedCache(context: Context) {

    private val file = File(context.filesDir, FILE_NAME)

    fun read(): List<FeedItem> = runCatching {
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        buildList(array.length()) {
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                val title = obj.optString("title")
                if (title.isBlank()) continue
                add(
                    FeedItem(
                        id = obj.optString("id"),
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
    }.getOrDefault(emptyList())

    fun write(items: List<FeedItem>) {
        runCatching {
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
            // Written beside the cache and then swapped in, so a crash or a full disk mid-write
            // leaves the previous cache intact instead of half a file.
            val partial = File(file.parentFile, "$FILE_NAME.tmp")
            partial.writeText(array.toString())
            if (!partial.renameTo(file)) partial.delete()
        }
    }

    private companion object {
        const val FILE_NAME = "feed-cache.json"
    }
}
