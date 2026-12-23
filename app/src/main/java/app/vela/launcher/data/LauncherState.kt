/**
 * The launcher's saved state, read as two snapshots instead of thirty separate values.
 *
 * [LauncherSettings] holds the switches and numbers from Home settings; [LayoutData] holds what is
 * where: the desktop, the dock, the grid, drawer tabs, names and hidden apps, feeds. Each is decoded
 * once per change of the settings file and only passed on when it actually differs, so flipping a
 * feed switch no longer redraws the home screen, and moving an icon no longer re-reads every switch.
 */
package app.vela.launcher.data

import android.appwidget.AppWidgetManager

/** Every switch and number in Home settings, with the values a new install starts from. */
data class LauncherSettings(
    val doubleTapLock: Boolean = true,
    val swipeDownNotifications: Boolean = true,
    val rotateHome: Boolean = false,
    /** "Lock home screen". Unlocking from an empty spot's menu lasts only until you leave home. */
    val homeLock: Boolean = false,
    val showHomeLabels: Boolean = true,
    /** The icon shape picked in Wallpaper & style, by key; empty follows the system's mask. */
    val iconShape: String = "",
    /** New apps get an icon on the home screen when they are installed. */
    val addNewApps: Boolean = false,
    val notificationDots: Boolean = true,
    /** True once the "make Vela your home app" prompt has been answered. */
    /** The feed page is opt-in, as in Loom: off means the swipe never opens it. */
    val feedEnabled: Boolean = false,
    /** Loom's "large images" feed style: full-width pictures instead of thumbnails. */
    val feedLargeImages: Boolean = false,
    /** Reader text size step, 0 to 4; 1 is the default. */
    val feedTextSize: Int = 1,
    /** Background refresh interval in minutes; 0 means only when the feed opens. */
    val feedRefreshMinutes: Int = 180,
    /** The feed widget's height in dp, chosen with its handle; 0 means the widget's own height. */
    val feedWidgetHeight: Int = 0,
    /** True puts the widget above the Coming up card instead of below it. */
    val feedWidgetFirst: Boolean = false,
    /** How many days of articles the feed keeps; Loom's 7/30/90/365 choice. */
    val feedKeepDays: Int = 30,
    val feedWifiOnly: Boolean = false,
    /** False until the settings file has been read once, so nothing acts on the defaults above. */
    val loaded: Boolean = false,
)

/** Where everything is: the desktop, the dock and the lists the drawer and feed are built from. */
data class LayoutData(
    val grid: GridConfig = GridConfig(),
    val homeItems: List<HomeItem> = emptyList(),
    /** An id for each desktop page, which stays the page's own when the ones before it go. */
    val pageIds: List<Int> = listOf(0),
    /** The dock's slots in the order the user arranged them. */
    val dockSlots: List<DockSlot> = emptyList(),
    /** False until the dock has been filled once, so an emptied dock is never refilled. */
    val dockSeeded: Boolean = false,
    val tabs: List<DrawerTab> = emptyList(),
    val activeTabId: String? = null,
    /** Names of the user's own, keyed by app key. */
    val labels: Map<String, String> = emptyMap(),
    /** App keys hidden from the drawer; they still work from the home screen and dock. */
    val hiddenKeys: Set<String> = emptySet(),
    val feeds: List<FeedSource> = emptyList(),
    /** The widget at the top of the feed. */
    val feedWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
    /** False until the settings file has been read once. */
    val loaded: Boolean = false,
) {
    /** Pages to show: the ones something is on, or a single empty one. */
    val pageCount: Int get() = pageIds.size

    /** The id of page [index], also for one that is shown but not saved yet: the id it would get. */
    fun pageId(index: Int): Int = pageIdsFor(pageIds, maxOf(pageCount, index + 1))[index]
}
