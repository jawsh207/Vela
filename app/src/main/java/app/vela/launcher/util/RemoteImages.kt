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
 * A deliberately small image loader for feed pictures: download and decode on IO at about the size
 * they are shown at, keep recent ones in a memory-sized cache, and never throw. Keeping this in-house avoids pulling an image library into a launcher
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

    /** The picture at [url] if it is in memory; see [load] for [tilePx]. */
    fun cached(url: String?, tilePx: Int = 0): ImageBitmap? = url?.let {
        // One for the whole screen will do for a tile, but not the other way round.
        cache.get(it) ?: if (tilePx > 0) cache.get(tileKey(it, tilePx)) else null
    }

    private fun tileKey(url: String, tilePx: Int) = "$tilePx $url"

    /**
     * The picture at [url], for the width of the screen, or for a square tile of [tilePx] when that is
     * given: a list full of tiles would otherwise hold a screenful of pixels for each.
     */
    suspend fun load(url: String?, tilePx: Int = 0): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        cached(url, tilePx)?.let { return it }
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
                decodeScaled(bytes, tilePx)?.asImageBitmap()?.also {
                    cache.put(if (tilePx > 0) tileKey(url, tilePx) else url, it)
                }
            }.getOrNull().also { connection?.disconnect() }
        }
    }

    /**
     * How many times smaller a [width] by [height] picture can be decoded, by halving for as long as
     * that leaves enough: [MAX_SIDE_PX] on the long side for the screen, so a 4000-pixel photo becomes
     * a 2000-pixel one, a quarter of the memory; or [tilePx] on the short side, which fills a tile.
     */
    internal fun sampleFor(width: Int, height: Int, tilePx: Int): Int {
        val side = if (tilePx > 0) minOf(width, height) else maxOf(width, height)
        val enough = if (tilePx > 0) tilePx else MAX_SIDE_PX
        var sample = 1
        while (side / (sample * 2) >= enough) sample *= 2
        return sample
    }

    private fun decodeScaled(bytes: ByteArray, tilePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = sampleFor(bounds.outWidth, bounds.outHeight, tilePx)
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }
}
