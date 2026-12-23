/**
 * The launcher's data types: apps and their keys, profiles, shortcuts, drawer tabs, feeds and
 * articles, the Coming up card, and what the desktop and dock hold.
 */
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
    /** Which kind of profile the app is installed in. */
    val profileKind: ProfileKind = ProfileKind.PERSONAL,
    /** True while the app's profile is paused (work apps off) or locked (Private Space). */
    val paused: Boolean = false,
    /** The app's own name; [label] is the one shown, which can be the user's. */
    val ownLabel: String = label,
) {
    val key: String get() = appKey(packageName, activityName, profileSerial)

    /**
     * What drawer tabs remember the app by: its package (and profile), not its activity, so an
     * app stays in its tab after an update that renames its launcher activity, as in Loom.
     */
    val tabKey: String get() = tabKeyOf(key)

    /** True for apps installed in a work profile, Private Space or another profile. */
    val isManagedProfile: Boolean get() = profileSerial != null
}

/**
 * What to save when an app's name is set to [typed]: null, for no name of the user's own, when that
 * is blank or the app's own name ([AppEntry.ownLabel]).
 */
fun customLabel(typed: String, ownLabel: String): String? =
    typed.trim().takeIf { it.isNotEmpty() && it != ownLabel }

/** The kinds of profile a launcher shows apps from. */
enum class ProfileKind { PERSONAL, WORK, PRIVATE, OTHER }

/** One profile on the phone and whether its apps can be used right now. */
data class ProfileInfo(
    val user: UserHandle,
    val serial: Long?,
    val kind: ProfileKind,
    /** Work apps paused, or Private Space locked. */
    val paused: Boolean,
)

/**
 * The drawer-tab key for a stored app key: the package and any profile suffix, without the
 * activity. Tab keys stored by earlier versions (full app keys) are turned into this on reading.
 */
fun tabKeyOf(appKey: String): String {
    val profile = appKey.substringAfter('@', missingDelimiterValue = "")
    val pkg = appKey.substringBefore('@').substringBefore('/')
    return if (profile.isEmpty()) pkg else "$pkg@$profile"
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

/** A user-named drawer tab holding a hand-picked set of apps, by [AppEntry.tabKey]. */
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
    /** The feed's own text for the article, as HTML; only set on a story fresh from its feed. */
    val content: String? = null,
)

/** Whether a Coming up row is the next alarm or a calendar event. */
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
enum class HomeItemKind { APP, FOLDER, WIDGET, SHORTCUT }

/**
 * A shortcut an app asked to pin to the home screen ("Add to home screen" in a browser, a contact,
 * a chat), as Android hands it over. The launcher stores what it needs to show and start it again.
 */
data class PinnedShortcut(
    val id: String,
    val packageName: String,
    /** The profile's serial number, or null for the phone's own user. */
    val profileSerial: Long?,
    val label: String,
)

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
    /** For [HomeItemKind.SHORTCUT]: the pinned shortcut. */
    val shortcut: PinnedShortcut? = null,
    /**
     * For a widget: its provider's component, so a restored backup can offer the same widget
     * again. Android ties a placed widget to one install, so a restored widget comes back as a
     * placeholder (no [appWidgetId]) that is set up again with one tap.
     */
    val widgetProvider: String? = null,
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

/** Which articles are starred and which have been read, by article id. */
data class FeedMarkSets(
    val starred: Set<String> = emptySet(),
    val read: Set<String> = emptySet(),
)
