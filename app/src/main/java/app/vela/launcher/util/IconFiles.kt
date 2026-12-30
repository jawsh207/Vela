/**
 * Drawn app icons kept on the phone, so that Vela doesn't draw every one again each time it starts.
 */
package app.vela.launcher.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.security.MessageDigest

/**
 * The icons as pictures in [folder], one file each. A file is named after everything its picture
 * depends on, so one that is out of date is simply never found, and [keepOnly] clears it away.
 *
 * They are in the app's cache, which Android may empty at any time: a missing one is drawn again.
 */
class IconFiles(private val folder: File) {

    /** The picture saved as [name]; null when there is none or it can't be read. */
    fun read(name: String): Bitmap? = runCatching {
        File(folder, name).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    }.getOrNull()

    /** Saves [icon] as [name]: written beside its place and then swapped in, so never half there. */
    fun write(name: String, icon: Bitmap) {
        runCatching {
            folder.mkdirs()
            val partial = File(folder, "$name.tmp")
            val written = partial.outputStream().use { icon.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!written || !partial.renameTo(File(folder, name))) partial.delete()
        }
    }

    /** Deletes every picture but those in [names]: of apps that are gone, or looked different then. */
    fun keepOnly(names: Set<String>) {
        folder.listFiles()?.forEach { file -> if (file.name !in names) file.delete() }
    }
}

/**
 * The file name for the icon of the app with [appKey], from the installed copy at [source], drawn to
 * [look]: the size, shape, colours and anything else that is the same for all icons. An update puts
 * an app in another place, so its new icon gets another name.
 */
fun iconFileName(appKey: String, source: String, look: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(listOf(appKey, source, look).joinToString("\n").toByteArray())
        .take(16)
        .joinToString("") { "%02x".format(it) } + ".png"
