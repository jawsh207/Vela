/**
 * The credits and licence texts the app carries, read for the page in Home settings.
 */
package app.vela.launcher.util

import android.content.Context

/** The app's licence files; the build copies them from the top of the repository into the app. */
object Licences {

    /** Who made the parts of Vela that come from elsewhere, and on what terms. */
    const val CREDITS = "NOTICE"

    /** The licences themselves, by name. */
    val texts = listOf(
        "Apache License 2.0" to "LICENSE",
        "MIT License" to "MIT.txt",
        "SIL Open Font License 1.1" to "OFL-1.1.txt",
    )

    /** The paragraphs of one of the files; empty if it is missing. */
    fun read(context: Context, file: String): List<String> = runCatching {
        context.assets.open("licences/$file").bufferedReader().use { paragraphsOf(it.readText()) }
    }.getOrDefault(emptyList())
}

/**
 * The paragraphs of a text file whose lines were broken by hand to one width, with those breaks taken
 * out so they can wrap to a phone's screen instead. A break is kept where the next word would still
 * have fitted on the line, since then it was put there on purpose: after a name or a copyright line.
 */
fun paragraphsOf(text: String): List<String> {
    // A line of dashes between two sections separates them as an empty line does.
    val lines = text.lines().map { line -> if (line.any(Char::isLetterOrDigit)) line.trimEnd() else "" }
    val width = usualWidth(lines)
    val out = mutableListOf<StringBuilder>()
    var previous = ""
    lines.forEach { line ->
        when {
            line.isEmpty() -> Unit
            previous.isEmpty() -> out += StringBuilder(line.trim())
            else -> {
                val nextWord = line.trim().substringBefore(' ')
                val fitted = previous.length + 1 + nextWord.length <= width
                out.last().append(if (fitted) '\n' else ' ').append(line.trim())
            }
        }
        previous = line
    }
    return out.map { it.toString() }
}

/**
 * About how wide the text was made. Most lines are full, give or take a word, and the few that are
 * much longer, like web addresses, don't count.
 */
private fun usualWidth(lines: List<String>): Int {
    val lengths = lines.filter { it.isNotEmpty() }.map { it.length }.sorted()
    return if (lengths.isEmpty()) 0 else lengths[lengths.size * 3 / 4] * 95 / 100
}
