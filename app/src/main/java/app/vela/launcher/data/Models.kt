package app.vela.launcher.data

import android.appwidget.AppWidgetManager
import android.os.UserHandle
import androidx.compose.ui.graphics.ImageBitmap

/**
 * A launchable activity, already resolved into everything the UI needs.
 *
 * [key] is what the desktop, dock, tabs, names and hidden list store. For the phone's own user it
 * is the flattened component name, as it always was, so existing layouts keep working. For another
 * profile (a work profile, Private Space) it adds that profile's serial number after an `@`,
 * because the same app can be installed in both and each copy needs its own place and icon.
 */
data class AppEntry(
    val label: String,
    val packageName: String,
    val activityName: String,
    val icon: ImageBitmap?,
    val user: UserHandle,
    /** The profile's serial number, or null for the phone's own user. */
    val profileSerial: Long? = null,
) {
    val key: String get() = appKey(packageName, activityName, profileSerial)

    /** True for apps installed in a work profile, Private Space or another profile. */
    val isManagedProfile: Boolean get() = profileSerial != null
}

/** The stored key for an app; see [AppEntry.key]. */
fun appKey(packageName: String, activityName: String, profileSerial: Long?): String =
    if (profileSerial == null) "$packageName/$activityName" else "$packageName/$activityName@$profileSerial"

/** A dynamic, pinned or manifest shortcut published by an app, as its long-press menu shows them. */
data class AppShortcut(
    val id: String,
    val label: String,
    val icon: ImageBitmap?,
    val packageName: String,
    val user: UserHandle,
)

/** A user-named drawer tab holding a hand-picked set of apps. */
data class DrawerTab(
    val id: String,
    val name: String,
    val appKeys: Set<String>,
)

/** One RSS, Atom or JSON feed the reader pulls, optionally grouped into a folder. */
data class FeedSource(
    val id: String,
    val name: String,
    val url: String,
    val folder: String? = null,
)

/** One article, normalised from RSS 2.0, RSS 1.0 (RDF) or Atom. */
data class FeedItem(
    val id: String,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val link: String?,
    val summary: String?,
    val imageUrl: String?,
    val publishedAt: Long?,
)

enum class AgendaKind { ALARM, EVENT }

/** A single row in the "up next" card: the next alarm or a calendar event. */
data class AgendaItem(
    val kind: AgendaKind,
    val title: String,
    val detail: String?,
    val startMillis: Long,
    val endMillis: Long? = null,
    val allDay: Boolean = false,
)

/** Snapshot of the feed reader, including per-source failures so they can be surfaced. */
data class FeedState(
    val items: List<FeedItem> = emptyList(),
    val loading: Boolean = false,
    val lastRefreshedAt: Long = 0L,
    val errors: Map<String, String> = emptyMap(),
)

/** What a desktop cell holds. */
enum class HomeItemKind { APP, FOLDER, WIDGET }

/**
 * The apps inside a folder tile. A smart folder draws itself as its first app's icon and opens by
 * swiping up, so it behaves like that app until you want the rest.
 */
data class HomeFolder(
    val name: String,
    val appKeys: List<String>,
    val smart: Boolean = false,
)

/**
 * One slot in the dock: an app shortcut, or a folder of apps, just as a desktop cell can be.
 * A dock folder keeps the same cover mode as a desktop one.
 */
data class DockSlot(
    val id: String,
    val appKey: String? = null,
    val folder: HomeFolder? = null,
)

/**
 * One placement on the desktop grid. [col] and [row] are the top-left cell; widgets keep their
 * span because they are full-width and two rows tall.
 */
data class HomeItem(
    val id: String,
    val kind: HomeItemKind,
    val col: Int,
    val row: Int,
    val page: Int = 0,
    val appKey: String? = null,
    val folder: HomeFolder? = null,
    val appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
    val spanCols: Int = 1,
    val spanRows: Int = 1,
) {
    fun covers(col: Int, row: Int): Boolean =
        col >= this.col && col < this.col + spanCols &&
            row >= this.row && row < this.row + spanRows
}

/** Presets offered as suggestions in Feed sources; a fresh install starts with no feeds. */
object DefaultFeeds {
    val sources: List<FeedSource> = listOf(
        FeedSource(id = "verge", name = "The Verge", url = "https://www.theverge.com/rss/index.xml"),
        FeedSource(id = "ars", name = "Ars Technica", url = "https://feeds.arstechnica.com/arstechnica/index"),
        FeedSource(id = "hn", name = "Hacker News", url = "https://hnrss.org/frontpage"),
        FeedSource(id = "androidpolice", name = "Android Police", url = "https://www.androidpolice.com/feed/"),
    )
}
