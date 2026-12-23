/**
 * Reading and writing plain-text files the person picks, used for OPML import and export.
 */
package app.vela.launcher.util

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream

/** Plain-text files through the system picker, used for OPML. */
object TextFiles {

    suspend fun read(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Could not open the chosen file")
            BufferedInputStream(stream).use { input ->
                input.readBytes().toString(Charsets.UTF_8)
            }
        }
    }

    suspend fun write(context: Context, uri: Uri, text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("Could not open the chosen file")
            BufferedOutputStream(stream).use { output ->
                output.write(text.toByteArray(Charsets.UTF_8))
            }
        }
    }
}
