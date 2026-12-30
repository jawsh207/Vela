/**
 * Which apps have a notification, worked out from what comes and goes instead of from the whole list
 * each time.
 */
package app.vela.launcher.data

/**
 * Keeps the app of each notification now showing, by the notification's own key. A download or a
 * music player posts the same one again many times a minute, which changes nothing here.
 */
class NotifiedApps {
    private val appOf = HashMap<String, String>()

    /** The apps with at least one notification. */
    val apps: Set<String> get() = appOf.values.toSet()

    /** Whether the notification with this [key] is known already. */
    operator fun contains(key: String): Boolean = key in appOf

    /** A notification of [app] is showing. */
    fun add(key: String, app: String) {
        appOf[key] = app
    }

    /** The notification with this [key] is gone; says whether it was known. */
    fun remove(key: String): Boolean = appOf.remove(key) != null

    /** Forgets them all. */
    fun clear() = appOf.clear()
}
