/**
 * The backup file: one `.zip` holding one JSON entry, read and written through the system picker.
 */
package app.vela.launcher.util

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Reads and writes the `.zip` a Vela backup is: one JSON entry, saved wherever the user points the
 * system file picker. Nothing leaves the phone unless the file is moved by hand.
 */
object BackupArchive {
    private const val ENTRY = "vela-backup.json"

    suspend fun write(context: Context, uri: Uri, payload: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("Could not open the chosen file")
            ZipOutputStream(BufferedOutputStream(stream)).use { zip ->
                zip.putNextEntry(ZipEntry(ENTRY))
                zip.write(payload.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }

    suspend fun read(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Could not open the chosen file")
            ZipInputStream(BufferedInputStream(stream)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null && entry.isDirectory) entry = zip.nextEntry
                if (entry == null) error("The archive is empty")
                zip.readBytes().toString(Charsets.UTF_8)
            }
        }
    }
}
