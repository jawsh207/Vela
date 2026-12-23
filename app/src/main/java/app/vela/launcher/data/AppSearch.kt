/**
 * Finding apps by name in the drawer.
 */
package app.vela.launcher.data

/**
 * The [apps] whose name contains [query], best match first: names that start with it, then names
 * with a word that does, then the rest. Within each, the order of [apps] is kept. The first is what
 * the keyboard's search key opens.
 */
fun <T> searchByName(apps: List<T>, query: String, name: (T) -> String): List<T> {
    val wanted = query.trim()
    if (wanted.isEmpty()) return apps
    return apps.mapNotNull { app -> matchRank(name(app), wanted)?.let { app to it } }
        .sortedBy { (_, rank) -> rank }
        .map { (app, _) -> app }
}

/** 0 for a name starting with [wanted], 1 for a word starting with it, 2 for anywhere else. */
private fun matchRank(name: String, wanted: String): Int? {
    var at = name.indexOf(wanted, ignoreCase = true)
    if (at < 0) return null
    if (at == 0) return 0
    while (at >= 0) {
        if (!name[at - 1].isLetterOrDigit()) return 1
        at = name.indexOf(wanted, at + 1, ignoreCase = true)
    }
    return 2
}
