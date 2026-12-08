/**
 * A small image loader for feed thumbnails and article pictures, with a little memory cache.
 */
package app.vela.launcher.util

import java.io.InputStream
import java.io.ByteArrayOutputStream
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * A deliberately small image loader for feed pictures: download and decode on IO at no more than
 * screen size, keep recent ones in a memory-sized cache, and never throw. Keeping this in-house avoids pulling an image library into a launcher
 * for what is at most a postage-stamp preview.
 */
object RemoteImages {

    /** A download larger than this is a full photo nobody asked for; it is left alone. */
    private const val MAX_BYTES = 4 * 1024 * 1024

    /** Pictures are decoded no wider than a phone screen needs. */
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
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Vela (Android launcher)")
                }
                val bytes = connection!!.inputStream.use { stream -> readLimited(stream) } ?: return@runCatching null
                decodeScaled(bytes)?.asImageBitmap()?.also { cache.put(url, it) }
            }.getOrNull().also { connection?.disconnect() }
        }
    }

    /** Reads at most [MAX_BYTES], or null when the picture is bigger than that. */
    private fun readLimited(stream: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > MAX_BYTES) return null
        }
        return out.toByteArray()
    }

    /**
     * Decodes at a size no bigger than the screen needs, by halving while it's still more than
     * twice that: a 4000-pixel photo becomes a 1000-pixel one, a quarter of the memory per side.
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
