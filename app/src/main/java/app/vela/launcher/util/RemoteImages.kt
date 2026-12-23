/**
 * A small image loader for feed thumbnails and article pictures, with a little memory cache.
 */
package app.vela.launcher.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection

/**
 * A deliberately small image loader for feed pictures: download and decode on IO at no more than
 * screen size, keep recent ones in a memory-sized cache, and never throw. Keeping this in-house avoids pulling an image library into a launcher
 * for what is at most a postage-stamp preview.
 */
object RemoteImages {

    /** A download larger than this is a full photo nobody asked for; it is left alone. */
    private const val MAX_BYTES = 4 * 1024 * 1024

    /** About as wide as a phone screen needs; see [decodeScaled]. */
    private const val MAX_SIDE_PX = 1440

    // Sized by memory rather than count: a few large article pictures or many thumbnails.
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 16).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    fun cached(url: String?): ImageBitmap? = url?.let { cache.get(it) }

    suspend fun load(url: String?): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            runCatching {
                connection = Http.open(url) {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    setRequestProperty("User-Agent", Http.USER_AGENT)
                }
                val bytes = connection!!.inputStream.use { it.readAtMost(MAX_BYTES + 1) }
                if (bytes.size > MAX_BYTES) return@runCatching null
                decodeScaled(bytes)?.asImageBitmap()?.also { cache.put(url, it) }
            }.getOrNull().also { connection?.disconnect() }
        }
    }

    /**
     * Decodes at about the size the screen needs, by halving for as long as that leaves at least
     * [MAX_SIDE_PX]: a 4000-pixel photo becomes a 2000-pixel one, a quarter of the memory.
     */
    private fun decodeScaled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE_PX) sample *= 2
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }
}
