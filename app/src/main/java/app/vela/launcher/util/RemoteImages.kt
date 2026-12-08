/**
 * A small image loader for feed thumbnails and article pictures, with a little memory cache.
 */
package app.vela.launcher.util

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * A deliberately small image loader for feed thumbnails: decode on IO, cache a handful of
 * bitmaps, and never throw. Keeping this in-house avoids pulling an image library into a launcher
 * for what is at most a postage-stamp preview.
 */
object RemoteImages {

    private const val MAX_ENTRIES = 32
    private const val MAX_BYTES = 3 * 1024 * 1024

    private val cache = object : LruCache<String, ImageBitmap>(MAX_ENTRIES) {}

    fun cached(url: String?): ImageBitmap? = url?.let { cache.get(it) }

    suspend fun load(url: String?): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Vela/0.1 (Android launcher)")
                }
                connection.inputStream.use { stream ->
                    val bytes = stream.readBytes()
                    if (bytes.size > MAX_BYTES) return@use null
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?.asImageBitmap()
                        ?.also { cache.put(url, it) }
                }
            }.getOrNull()
        }
    }
}
