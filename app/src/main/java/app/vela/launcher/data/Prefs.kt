/**
 * Everything Vela saves about the home screen and its settings, in one Preferences DataStore file:
 * the desktop, dock, grid, tabs, names, hidden apps, feeds and switches, and backups of all of it.
 * Every change is one transaction, so quick drags can't lose each other's changes.
 */
package app.vela.launcher.data

import app.vela.launcher.feed.storiesFromJson
import app.vela.launcher.feed.storiesToJson
import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID

/**
 * A file damaged beyond reading starts over empty. Losing the layout is bad, but a home app that
 * stops every time it opens is worse, and a backup can still be restored.
 */
private val Context.velaStore: DataStore<Preferences> by preferencesDataStore(
    name = "vela",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * The saved layout and settings; see the file description. Lists (the desktop, dock, tabs,
 * feeds) are stored as JSON, so each is one value that changes in one step.
 */
class Prefs(private val context: Context) {

    private val data = context.velaStore.data

    /** Home settings' switches and numbers, passed on only when one of them changes. */
    val settings: Flow<LauncherSettings> = data.map(::decodeSettings).distinctUntilChanged()

    /** The desktop, dock, tabs, names and feeds, passed on only when one of them changes. */
    val layout: Flow<LayoutData> = data.map(::decodeLayout).distinctUntilChanged()

    suspend fun setFeeds(feeds: List<FeedSource>) {
        context.velaStore.edit { prefs -> prefs[KEY_FEEDS] = encodeFeeds(feeds) }
    }

    suspend fun setWidgetId(id: Int) {
        context.velaStore.edit { prefs -> prefs[KEY_WIDGET_ID] = id }
    }

    suspend fun setActiveTabId(id: String?) {
        context.velaStore.edit { prefs ->
            if (id == null) prefs.remove(KEY_ACTIVE_TAB) else prefs[KEY_ACTIVE_TAB] = id
        }
    }

    /** Applies a change to the desktop in one read-modify-write so quick drags cannot interleave. */
    suspend fun updateHome(transform: (List<HomeItem>) -> List<HomeItem>) {
        context.velaStore.edit { prefs ->
            prefs.saveHome(transform(decodeHome(prefs[KEY_HOME])))
        }
    }

    /**
     * Stores a new grid shape and moves the desktop onto it in the same transaction, so the two can
     * never disagree.
     */
    suspend fun setGrid(config: GridConfig) {
        context.velaStore.edit { prefs ->
            prefs[KEY_GRID_COLUMNS] = config.columns.coerceIn(GridConfig.Columns)
            prefs[KEY_GRID_ROWS] = config.rows.coerceIn(GridConfig.Rows)
            prefs[KEY_GRID_DOCK] = config.dock.coerceIn(GridConfig.Columns)
            prefs[KEY_GRID_DRAWER] = config.drawerColumns.coerceIn(GridConfig.Columns)
            relayout(prefs)
        }
    }

    /**
     * Gives a new install the grid its display works out to (see [GridConfig.forScreen]), and
     * replaces the five-column default an earlier build forced on. A grid the user chose is kept,
     * so this only ever runs once.
     */
    suspend fun ensureDefaultGrid(widthDp: Int, heightDp: Int, smallestWidthDp: Int) {
        context.velaStore.edit { prefs ->
            val forced = prefs[KEY_FIVE_COLUMNS] == true
            if (prefs[KEY_GRID_COLUMNS] != null && !forced) return@edit
            val defaults = GridConfig.forScreen(widthDp, heightDp, smallestWidthDp)
            prefs[KEY_GRID_COLUMNS] = defaults.columns
            prefs[KEY_GRID_ROWS] = defaults.rows
            prefs[KEY_GRID_DOCK] = defaults.dock
            prefs[KEY_GRID_DRAWER] = defaults.drawerColumns
            prefs.remove(KEY_FIVE_COLUMNS)
            relayout(prefs)
        }
    }

    /**
     * Fits the stored desktop and dock to the stored grid, inside the caller's transaction. Dock
     * slots beyond the dock's size move to the desktop rather than being cut off, and the desktop
     * moves onto the grid with [migrateLayout], so nothing is lost either way.
     */
    private fun relayout(prefs: MutablePreferences) {
        val grid = decodeGrid(prefs)
        val dock = decodeDock(prefs[KEY_DOCK])
        val overflow = dock.drop(grid.dock).mapNotNull(::dockSlotAsHomeItem)
        val home = decodeHome(prefs[KEY_HOME])
        val result = migrateLayout(home, grid, pagesUsed(home), overflow)
        prefs.saveHome(result.items)
        if (dock.size > grid.dock) prefs[KEY_DOCK] = encodeDock(dock.take(grid.dock))
    }

    /** Moves any dock slots the dock has no room for onto the desktop. Does nothing otherwise. */
    suspend fun fitDockToGrid() {
        context.velaStore.edit { prefs ->
            if (decodeDock(prefs[KEY_DOCK]).size > decodeGrid(prefs).dock) relayout(prefs)
        }
    }

    /** Gives an app a name of the user's own; null or blank puts the original name back. */
    suspend fun setLabel(appKey: String, label: String?) {
        context.velaStore.edit { prefs ->
            val current = decodeLabels(prefs[KEY_LABELS]).toMutableMap()
            val clean = label?.trim()
            if (clean.isNullOrEmpty()) current.remove(appKey) else current[appKey] = clean
            prefs[KEY_LABELS] = encodeLabels(current)
        }
    }

    suspend fun setHidden(appKey: String, hidden: Boolean) {
        context.velaStore.edit { prefs ->
            val current = (prefs[KEY_HIDDEN] ?: emptySet()).toMutableSet()
            if (hidden) current.add(appKey) else current.remove(appKey)
            prefs[KEY_HIDDEN] = current
        }
    }

    suspend fun setDoubleTapLock(enabled: Boolean) {
        context.velaStore.edit { prefs -> prefs[KEY_DOUBLE_TAP_LOCK] = enabled }
    }

    suspend fun setSwipeDownNotifications(enabled: Boolean) {
        context.velaStore.edit { prefs -> prefs[KEY_SWIPE_DOWN] = enabled }
    }

    suspend fun setHomeLock(enabled: Boolean) {
        context.velaStore.edit { prefs -> prefs[KEY_HOME_LOCK] = enabled }
    }

    suspend fun setRotateHome(enabled: Boolean) {
        context.velaStore.edit { prefs -> prefs[KEY_ROTATE] = enabled }
    }

    suspend fun setShowHomeLabels(enabled: Boolean) {
        context.velaStore.edit { prefs -> prefs[KEY_HOME_LABELS] = enabled }
    }

    /**
     * Everything a backup holds, as JSON: the desktop (widgets as placeholders), the dock, the
     * grid, drawer tabs, feeds with [marks], renamed and hidden apps, and every setting. The starred
     * stories themselves, [starred], go along too: their website may have stopped listing them.
     */
    suspend fun exportSnapshot(marks: FeedMarkSets, starred: List<FeedItem>): String {
        val prefs = context.velaStore.data.first()
        val grid = decodeGrid(prefs)
        // A widget's id means nothing on another install, so a backup keeps only which widget it
        // was and where; a widget placed before Vela remembered that is left out.
        val home = decodeHome(prefs[KEY_HOME])
            .filterNot { it.kind == HomeItemKind.WIDGET && it.widgetProvider == null }
            .map { if (it.kind == HomeItemKind.WIDGET) it.copy(appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID) else it }
        return JSONObject().apply {
            put("version", SNAPSHOT_VERSION)
            put(
                "grid",
                JSONObject().apply {
                    put("columns", grid.columns)
                    put("rows", grid.rows)
                    put("dock", grid.dock)
                    put("drawerColumns", grid.drawerColumns)
                },
            )
            put("home", encodeHome(home))
            put("dock", dockToJson(decodeDock(prefs[KEY_DOCK])))
            // Only read by versions before 0.3.5: pages now follow from what is on them.
            put("homePages", pagesUsed(home))
            put("tabs", prefs[KEY_TABS] ?: "[]")
            put("feeds", prefs[KEY_FEEDS] ?: "[]")
            put("labels", prefs[KEY_LABELS] ?: "{}")
            put("hidden", JSONArray(prefs[KEY_HIDDEN]?.toList().orEmpty()))
            put("activeTab", prefs[KEY_ACTIVE_TAB] ?: JSONObject.NULL)
            put("doubleTapLock", prefs[KEY_DOUBLE_TAP_LOCK] ?: true)
            put("swipeDownNotifications", prefs[KEY_SWIPE_DOWN] ?: true)
            put("rotateHome", prefs[KEY_ROTATE] ?: false)
            put("homeLock", prefs[KEY_HOME_LOCK] ?: false)
            put("showHomeLabels", prefs[KEY_HOME_LABELS] ?: true)
            put("feedEnabled", prefs[KEY_FEED_ENABLED] ?: false)
            put("feedLargeImages", prefs[KEY_FEED_IMAGES] ?: false)
            put("feedTextSize", prefs[KEY_FEED_TEXT_SIZE] ?: 1)
            put("feedRefreshMinutes", prefs[KEY_FEED_REFRESH] ?: 180)
            put("feedWidgetHeight", prefs[KEY_WIDGET_HEIGHT] ?: 0)
            put("feedWidgetFirst", prefs[KEY_WIDGET_FIRST] ?: false)
            put("feedKeepDays", prefs[KEY_FEED_KEEP] ?: 30)
            put("feedWifiOnly", prefs[KEY_FEED_WIFI] ?: false)
            put("notificationDots", prefs[KEY_DOTS] ?: true)
            put("addNewApps", prefs[KEY_ADD_NEW_APPS] ?: false)
            put("iconShape", prefs[KEY_ICON_SHAPE] ?: "")
            put("starred", JSONArray(marks.starred.toList()))
            put("read", JSONArray(marks.read.toList()))
            put("starredStories", storiesToJson(starred))
        }.toString(2)
    }

    /**
     * Applies a backup, except for its stories (see [backedUpFeed]). False, with nothing changed, when
     * the file is not a Vela backup this version understands.
     *
     * Android ties a placed widget to the install that created it, so home screen widgets come back
     * as placeholders (no widget id) that are set up again with one tap, and the feed's widget slot
     * comes back empty. Apps that are not installed on this phone are left out, like Loom.
     */
    suspend fun importSnapshot(raw: String, installed: InstalledApps): Boolean {
        val root = backupOf(raw) ?: return false

        val rawGrid = root.optJSONObject("grid")
        val grid = GridConfig(
            columns = (rawGrid?.optInt("columns") ?: 4).coerceIn(GridConfig.Columns),
            rows = (rawGrid?.optInt("rows") ?: 5).coerceIn(GridConfig.Rows),
            dock = (rawGrid?.optInt("dock") ?: GridConfig.DefaultDock).coerceIn(GridConfig.Columns),
            drawerColumns = (rawGrid?.optInt("drawerColumns") ?: 4).coerceIn(GridConfig.Columns),
        )

        val restoredHome = decodeHome(root.optString("home"))
            .filterNot { it.kind == HomeItemKind.WIDGET && it.widgetProvider == null }
            .map { if (it.kind == HomeItemKind.WIDGET) it.copy(appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID) else it }
            .let { home -> homeWithInstalled(home, installed) }

        val hiddenArray = root.optJSONArray("hidden")
        val hidden = buildSet {
            if (hiddenArray != null) {
                for (index in 0 until hiddenArray.length()) {
                    hiddenArray.optString(index).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }

        context.velaStore.edit { prefs ->
            prefs[KEY_GRID_COLUMNS] = grid.columns
            prefs[KEY_GRID_ROWS] = grid.rows
            prefs[KEY_GRID_DOCK] = grid.dock
            prefs[KEY_GRID_DRAWER] = grid.drawerColumns
            prefs.remove(KEY_PAGE_IDS)
            prefs.saveHome(restoredHome)
            root.optJSONArray("dock")?.let { array ->
                prefs[KEY_DOCK] = encodeDock(dockWithInstalled(dockFromJson(array), installed))
            }
            relayout(prefs)
            prefs[KEY_TABS] = root.optString("tabs", "[]")
            prefs[KEY_FEEDS] = root.optString("feeds", "[]")
            prefs[KEY_LABELS] = root.optString("labels", "{}")
            prefs[KEY_HIDDEN] = hidden
            prefs.remove(KEY_ACTIVE_TAB)
            root.optString("activeTab")
                .takeIf { it.isNotBlank() && !root.isNull("activeTab") }
                ?.let { prefs[KEY_ACTIVE_TAB] = it }
            prefs[KEY_DOUBLE_TAP_LOCK] = root.optBoolean("doubleTapLock", true)
            prefs[KEY_SWIPE_DOWN] = root.optBoolean("swipeDownNotifications", true)
            prefs[KEY_ROTATE] = root.optBoolean("rotateHome", false)
            prefs[KEY_HOME_LOCK] = root.optBoolean("homeLock", false)
            prefs[KEY_HOME_LABELS] = root.optBoolean("showHomeLabels", true)
            prefs[KEY_FEED_ENABLED] = root.optBoolean("feedEnabled", false)
            prefs[KEY_FEED_IMAGES] = root.optBoolean("feedLargeImages", false)
            prefs[KEY_FEED_TEXT_SIZE] = root.optInt("feedTextSize", 1).coerceIn(0, 4)
            prefs[KEY_FEED_REFRESH] = root.optInt("feedRefreshMinutes", 180).coerceAtLeast(0)
            prefs[KEY_WIDGET_HEIGHT] = root.optInt("feedWidgetHeight", 0).coerceAtLeast(0)
            prefs[KEY_WIDGET_FIRST] = root.optBoolean("feedWidgetFirst", false)
            prefs[KEY_FEED_KEEP] = root.optInt("feedKeepDays", 30).coerceAtLeast(1)
            prefs[KEY_FEED_WIFI] = root.optBoolean("feedWifiOnly", false)
            prefs[KEY_DOTS] = root.optBoolean("notificationDots", true)
            prefs[KEY_ADD_NEW_APPS] = root.optBoolean("addNewApps", false)
            prefs[KEY_ICON_SHAPE] = root.optString("iconShape", "")
            prefs[KEY_WIDGET_ID] = AppWidgetManager.INVALID_APPWIDGET_ID
        }
        return true
    }

    /**
     * Puts an app on the desktop wherever there is room, in one step: [preferredPage] first, then
     * the pages after it, then any page, then a new page at the end. Returns the page it landed
     * on, so the home screen can show it.
     */
    suspend fun addHomeAppAnywhere(appKey: String, preferredPage: Int): Int = addHomeItemAnywhere(
        HomeItem(
            id = UUID.randomUUID().toString(),
            kind = HomeItemKind.APP,
            col = 0,
            row = 0,
            appKey = appKey,
        ),
        preferredPage,
    )

    /**
     * Puts any desktop item (an app, a pinned shortcut, a widget) where its size fits, the same way
     * as [addHomeAppAnywhere]. Its own cell and page are ignored. Returns the page it landed on.
     */
    suspend fun addHomeItemAnywhere(item: HomeItem, preferredPage: Int): Int {
        var landed = preferredPage
        context.velaStore.edit { prefs ->
            val current = decodeHome(prefs[KEY_HOME])
            val grid = decodeGrid(prefs)
            val w = item.spanCols.coerceIn(1, grid.columns)
            val h = item.spanRows.coerceIn(1, grid.rows)
            // The preferred page can be a new one that nothing is on yet.
            val pages = maxOf(pagesUsed(current), minOf(preferredPage + 1, MaxHomePages))
            val start = preferredPage.coerceIn(0, pages - 1)
            val order = (start until pages) + (0 until start)
            var spot: Triple<Int, Int, Int>? = null
            for (page in order) {
                val cell = firstFreeCell(current, w, h, grid.columns, grid.rows, page) ?: continue
                spot = Triple(page, cell.first, cell.second)
                break
            }
            val (page, col, row) = spot ?: Triple(pages, 0, 0)
            val placed = prefs.saveHome(
                current + item.copy(page = page, col = col, row = row, spanCols = w, spanRows = h),
            )
            landed = placed.lastOrNull()?.page ?: page
        }
        return landed
    }

    /**
     * Makes a desktop item fill [block] on the page it is on. False, with nothing changed, when that
     * is off the grid or something else is there.
     */
    suspend fun resizeHomeItem(itemId: String, block: CellBlock): Boolean {
        var resized = false
        context.velaStore.edit { prefs ->
            val current = decodeHome(prefs[KEY_HOME])
            val item = current.firstOrNull { it.id == itemId } ?: return@edit
            val grid = decodeGrid(prefs)
            if (!fitsBlock(current, item, block, grid.columns, grid.rows)) return@edit
            prefs.saveHome(
                current.map {
                    if (it.id == itemId) {
                        it.copy(col = block.col, row = block.row, spanCols = block.spanCols, spanRows = block.spanRows)
                    } else {
                        it
                    }
                },
            )
            resized = true
        }
        return resized
    }

    /** Moves a desktop item to the first free spot on [page]; false when that page has no room. */
    suspend fun moveHomeItemToPage(itemId: String, page: Int): Boolean {
        var moved = false
        context.velaStore.edit { prefs ->
            val current = decodeHome(prefs[KEY_HOME])
            val item = current.firstOrNull { it.id == itemId } ?: return@edit
            val grid = decodeGrid(prefs)
            val others = current.filterNot { it.id == itemId }
            val cell = firstFreeCell(others, item.spanCols, item.spanRows, grid.columns, grid.rows, page)
                ?: return@edit
            prefs.saveHome(
                others + item.copy(page = page, col = cell.first, row = cell.second),
            )
            moved = true
        }
        return moved
    }

    /** Changes the folder a desktop tile holds; nothing else on the desktop is touched. */
    suspend fun updateHomeFolder(itemId: String, transform: (HomeFolder) -> HomeFolder) {
        updateHome { list ->
            list.map { item ->
                val folder = item.folder
                if (item.id == itemId && folder != null) item.copy(folder = transform(folder)) else item
            }
        }
    }

    /**
     * Takes an uninstalled app off the desktop and the dock in one step; see [withoutPackage].
     */
    suspend fun forgetPackage(packageName: String, serial: Long?) {
        context.velaStore.edit { prefs ->
            prefs.saveHome(withoutPackage(decodeHome(prefs[KEY_HOME]), packageName, serial))
            prefs[KEY_DOCK] = encodeDock(dockWithoutPackage(decodeDock(prefs[KEY_DOCK]), packageName, serial))
        }
    }

    /**
     * Moves an app dragged out of a folder onto (col, row) of [page], taking it out of the folder in
     * the same transaction (see [moveFolderAppToHome]). The folder is a desktop tile, or a dock slot
     * when [fromDock]. False, with nothing changed, when the app can't land there.
     */
    suspend fun moveFolderAppToHome(
        folderId: String,
        fromDock: Boolean,
        appKey: String,
        page: Int,
        col: Int,
        row: Int,
    ): Boolean {
        var moved = false
        context.velaStore.edit { prefs ->
            val home = decodeHome(prefs[KEY_HOME])
            val grid = decodeGrid(prefs)
            if (fromDock) {
                val slots = decodeDock(prefs[KEY_DOCK])
                val slot = slots.firstOrNull { it.id == folderId } ?: return@edit
                val folder = slot.folder ?: return@edit
                if (appKey !in folder.appKeys) return@edit
                val next = dropAppOnHome(home, appKey, page, col, row, grid.columns, grid.rows) ?: return@edit
                val remaining = folder.appKeys.filterNot { it == appKey }
                prefs[KEY_DOCK] = encodeDock(
                    if (remaining.isEmpty()) {
                        slots.filterNot { it.id == folderId }
                    } else {
                        slots.map { if (it.id == folderId) it.copy(folder = folder.copy(appKeys = remaining)) else it }
                    },
                )
                prefs.saveHome(next)
            } else {
                val next = moveFolderAppToHome(home, folderId, appKey, page, col, row, grid.columns, grid.rows)
                    ?: return@edit
                prefs.saveHome(next)
            }
            moved = true
        }
        return moved
    }

    /**
     * Adds an app to an exact cell of [page], used when a shortcut is dragged out of the drawer onto
     * the desktop. Dropped on an app or a folder the two fold into a folder there (see
     * [dropAppOnHome]). False when the cell holds a widget or lies outside the grid.
     */
    suspend fun addHomeAppAt(appKey: String, page: Int, col: Int, row: Int): Boolean {
        var added = false
        context.velaStore.edit { prefs ->
            val current = decodeHome(prefs[KEY_HOME])
            val grid = decodeGrid(prefs)
            val next = dropAppOnHome(
                current,
                appKey,
                page,
                col,
                row,
                grid.columns,
                grid.rows,
            ) ?: return@edit
            prefs.saveHome(next)
            added = true
        }
        return added
    }

    /**
     * Puts a freshly created widget on [page], as many cells big as its provider asks for: on the
     * block nearest to [near] (a column and row) when it was dropped somewhere, otherwise on the
     * first free one. Returns the new item's id, or null when that page has no room.
     */
    suspend fun placeHomeWidget(
        appWidgetId: Int,
        page: Int,
        spanCols: Int,
        spanRows: Int,
        provider: String?,
        near: Pair<Int, Int>? = null,
    ): String? {
        var placed: String? = null
        context.velaStore.edit { prefs ->
            val current = decodeHome(prefs[KEY_HOME])
            val grid = decodeGrid(prefs)
            val cols = spanCols.coerceIn(1, grid.columns)
            val rows = spanRows.coerceIn(1, grid.rows)
            val (nearCol, nearRow) = near ?: (0 to 0)
            val cell = if (near == null) {
                firstFreeCell(current, cols, rows, grid.columns, grid.rows, page)
            } else {
                nearestFreeCell(current, nearCol, nearRow, cols, rows, grid.columns, grid.rows, page)
            } ?: return@edit
            val id = UUID.randomUUID().toString()
            prefs.saveHome(
                current + HomeItem(
                    id = id,
                    kind = HomeItemKind.WIDGET,
                    col = cell.first,
                    row = cell.second,
                    page = page,
                    appWidgetId = appWidgetId,
                    spanCols = cols,
                    spanRows = rows,
                    widgetProvider = provider,
                ),
            )
            placed = id
        }
        return placed
    }

    /** Takes out empty pages kept by versions before 0.3.5, or left by anything else. */
    suspend fun tidyPages() {
        context.velaStore.edit { prefs ->
            // Nothing read may also mean it couldn't be read: that is never saved over.
            val home = decodeHome(prefs[KEY_HOME])
            if (home.isNotEmpty()) prefs.saveHome(home)
        }
    }

    /**
     * Tab mutations read-modify-write inside a single [edit] transaction. Doing it here instead of
     * in the UI means two quick taps can never drop one of the changes.
     */
    suspend fun addTab(name: String): String {
        val id = UUID.randomUUID().toString()
        context.velaStore.edit { prefs ->
            val current = decodeTabs(prefs[KEY_TABS])
            prefs[KEY_TABS] = encodeTabs(current + DrawerTab(id = id, name = name, appKeys = emptySet()))
        }
        return id
    }

    /**
     * Puts the drawer tabs in the order of [ids]. Tabs not named keep their place after the named
     * ones, so a tab added meanwhile is never lost.
     */
    suspend fun reorderTabs(ids: List<String>) {
        context.velaStore.edit { prefs ->
            val current = decodeTabs(prefs[KEY_TABS])
            val byId = current.associateBy { it.id }
            val ordered = ids.mapNotNull(byId::get)
            prefs[KEY_TABS] = encodeTabs(ordered + current.filterNot { it.id in ids })
        }
    }

    suspend fun renameTab(tabId: String, name: String) {
        context.velaStore.edit { prefs ->
            val current = decodeTabs(prefs[KEY_TABS])
            prefs[KEY_TABS] = encodeTabs(
                current.map { tab -> if (tab.id == tabId) tab.copy(name = name) else tab },
            )
        }
    }

    suspend fun deleteTab(tabId: String) {
        context.velaStore.edit { prefs ->
            val current = decodeTabs(prefs[KEY_TABS])
            prefs[KEY_TABS] = encodeTabs(current.filterNot { it.id == tabId })
        }
    }

    /** Adds an app to a tab or takes it out; [tabKey] is [AppEntry.tabKey]. */
    suspend fun toggleApp(tabId: String, tabKey: String) {
        context.velaStore.edit { prefs ->
            val current = decodeTabs(prefs[KEY_TABS])
            prefs[KEY_TABS] = encodeTabs(
                current.map { tab ->
                    if (tab.id != tabId) {
                        tab
                    } else {
                        tab.copy(
                            appKeys = if (tabKey in tab.appKeys) tab.appKeys - tabKey else tab.appKeys + tabKey,
                        )
                    }
                },
            )
        }
    }

    suspend fun addFeed(name: String, url: String, folder: String? = null) {
        context.velaStore.edit { prefs ->
            val raw = prefs[KEY_FEEDS]
            val current = if (raw == null) emptyList() else decodeFeeds(raw)
            if (current.any { it.url == url }) return@edit
            prefs[KEY_FEEDS] = encodeFeeds(
                current + FeedSource(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    url = url,
                    folder = folder?.trim()?.takeIf { it.isNotEmpty() },
                ),
            )
        }
    }

    /** Gives a feed another name; a blank one is ignored, since the lists would show nothing. */
    suspend fun renameFeed(id: String, name: String) {
        val shown = name.trim().ifEmpty { return }
        context.velaStore.edit { prefs ->
            val raw = prefs[KEY_FEEDS] ?: return@edit
            prefs[KEY_FEEDS] = encodeFeeds(decodeFeeds(raw).map { if (it.id == id) it.copy(name = shown) else it })
        }
    }

    suspend fun setFeedFolder(id: String, folder: String?) {
        context.velaStore.edit { prefs ->
            val raw = prefs[KEY_FEEDS]
            val current = if (raw == null) emptyList() else decodeFeeds(raw)
            prefs[KEY_FEEDS] = encodeFeeds(
                current.map { feed ->
                    if (feed.id == id) {
                        feed.copy(folder = folder?.trim()?.takeIf { it.isNotEmpty() })
                    } else {
                        feed
                    }
                },
            )
        }
    }

    /** Fills the dock the first time the app list is available; later removals stick. */
    suspend fun seedDock(keys: List<String>) {
        context.velaStore.edit { prefs ->
            if (prefs[KEY_DOCK] != null) return@edit
            val slots = keys.take(decodeGrid(prefs).dock).map(::dockAppSlot)
            prefs[KEY_DOCK] = encodeDock(slots)
        }
    }

    /** Moves [fromId] into [toId]'s place, for a drag that reorders the dock. */
    suspend fun moveDockSlotTo(fromId: String, toId: String) {
        context.velaStore.edit { prefs ->
            val current = decodeDock(prefs[KEY_DOCK]).toMutableList()
            val from = current.indexOfFirst { it.id == fromId }
            val to = current.indexOfFirst { it.id == toId }
            if (from < 0 || to < 0 || from == to) return@edit
            val moved = current.removeAt(from)
            current.add(to.coerceIn(0, current.size), moved)
            prefs[KEY_DOCK] = encodeDock(current)
        }
    }

    /**
     * Carries a dock slot onto an exact desktop cell in one transaction, so it is never in both
     * places or in neither. Empty space takes the whole slot, app shortcut or folder, as itself;
     * an app or folder already there folds the slot into it, the same rule a desktop drag
     * follows. [DropResult] says why anything else was refused.
     */
    suspend fun moveDockSlotToHome(slotId: String, page: Int, col: Int, row: Int): DropResult {
        var result = DropResult.NoRoom
        context.velaStore.edit { prefs ->
            val slots = decodeDock(prefs[KEY_DOCK])
            val slot = slots.firstOrNull { it.id == slotId } ?: return@edit
            val current = decodeHome(prefs[KEY_HOME])
            val grid = decodeGrid(prefs)
            if (col !in 0 until grid.columns || row !in 0 until grid.rows) return@edit
            val target = current.firstOrNull { it.page == page && it.covers(col, row) }
            if (target == null) {
                val appKey = slot.appKey
                val folder = slot.folder
                val placed = when {
                    appKey != null -> HomeItem(
                        id = UUID.randomUUID().toString(),
                        kind = HomeItemKind.APP,
                        col = col,
                        row = row,
                        page = page,
                        appKey = appKey,
                    )
                    folder != null -> HomeItem(
                        id = UUID.randomUUID().toString(),
                        kind = HomeItemKind.FOLDER,
                        col = col,
                        row = row,
                        page = page,
                        folder = folder,
                    )
                    else -> null
                }
                if (placed == null) return@edit
                prefs[KEY_DOCK] = encodeDock(slots.filterNot { it.id == slotId })
                prefs.saveHome(current + placed)
                result = DropResult.Landed
                return@edit
            }
            // Dropped on an icon: the two become one folder in that cell.
            val folded = foldKeysInto(target, dockSlotAppKeys(slot)) ?: return@edit
            prefs[KEY_DOCK] = encodeDock(slots.filterNot { it.id == slotId })
            prefs.saveHome(
                current.map { item -> if (item.id == target.id) folded else item },
            )
            result = DropResult.Landed
        }
        return result
    }

    /**
     * Folds a desktop tile into the dock slot it was dropped on: apps, a folder, or the whole of a
     * cover folder, with the desktop tile leaving as the slot becomes a folder. [DropResult] says
     * why a drop was refused.
     */
    suspend fun foldHomeItemIntoDockSlot(itemId: String, slotId: String): DropResult {
        var result = DropResult.NoRoom
        context.velaStore.edit { prefs ->
            val slots = decodeDock(prefs[KEY_DOCK])
            val slot = slots.firstOrNull { it.id == slotId } ?: return@edit
            val current = decodeHome(prefs[KEY_HOME])
            val item = current.firstOrNull { it.id == itemId } ?: return@edit
            val keys = when (item.kind) {
                HomeItemKind.APP -> listOfNotNull(item.appKey)
                HomeItemKind.FOLDER -> item.folder?.appKeys.orEmpty()
                HomeItemKind.WIDGET, HomeItemKind.SHORTCUT -> emptyList()
            }
            if (keys.isEmpty()) {
                result = DropResult.Unsupported
                return@edit
            }
            // The dock keeps one copy of an app, so an app already sitting elsewhere cannot fold.
            val elsewhere = slots.any { other ->
                other.id != slotId && keys.any { it in dockSlotAppKeys(other) }
            }
            if (elsewhere) {
                result = DropResult.AlreadyInDock
                return@edit
            }
            val existing = dockSlotAppKeys(slot)
            val added = keys.filterNot { it in existing }
            if (added.isEmpty() || existing.size + added.size > MaxFolderApps) return@edit
            val folder = HomeFolder(
                name = slot.folder?.name ?: "Folder",
                appKeys = existing + added,
                smart = slot.folder?.smart ?: false,
            )
            prefs[KEY_DOCK] = encodeDock(
                slots.map { other ->
                    if (other.id == slotId) DockSlot(id = other.id, folder = folder) else other
                },
            )
            prefs.saveHome(current.filterNot { it.id == itemId })
            result = DropResult.Landed
        }
        return result
    }

    /**
     * Carries a desktop tile into the dock at [index], leaving the desktop in the same transaction:
     * an app shortcut becomes a slot, a folder moves across as a dock folder with its name and
     * cover mode intact. [DropResult] says why a drop was refused.
     */
    suspend fun moveHomeItemToDock(itemId: String, index: Int): DropResult {
        var result = DropResult.NoRoom
        context.velaStore.edit { prefs ->
            val current = decodeHome(prefs[KEY_HOME])
            val item = current.firstOrNull { it.id == itemId } ?: return@edit
            val keys = when (item.kind) {
                HomeItemKind.APP -> listOfNotNull(item.appKey)
                HomeItemKind.FOLDER -> item.folder?.appKeys.orEmpty()
                HomeItemKind.WIDGET, HomeItemKind.SHORTCUT -> emptyList()
            }
            if (keys.isEmpty()) {
                result = DropResult.Unsupported
                return@edit
            }
            val slots = decodeDock(prefs[KEY_DOCK])
            // The dock keeps one copy of an app, so a folder carrying one already there stays put.
            if (keys.any { it in dockAppKeys(slots) }) {
                result = DropResult.AlreadyInDock
                return@edit
            }
            if (slots.size >= decodeGrid(prefs).dock) return@edit
            val slot = item.folder?.let { folder ->
                DockSlot(id = UUID.randomUUID().toString(), folder = folder)
            } ?: newDockSlot(slots, keys.first())
            val next = slots.toMutableList()
            next.add(index.coerceIn(0, next.size), slot)
            prefs[KEY_DOCK] = encodeDock(next)
            prefs.saveHome(current.filterNot { it.id == itemId })
            result = DropResult.Landed
        }
        return result
    }

    /** Adds an app from the drawer to the dock where it was dropped; see [dropAppOnDock]. */
    suspend fun addToDockAt(appKey: String, spot: DockSpot): DropResult {
        var result = DropResult.NoRoom
        context.velaStore.edit { prefs ->
            val (slots, outcome) = dropAppOnDock(decodeDock(prefs[KEY_DOCK]), appKey, spot, decodeGrid(prefs).dock)
            result = outcome
            if (outcome == DropResult.Landed) prefs[KEY_DOCK] = encodeDock(slots)
        }
        return result
    }

    /** Adds an app to the end of the dock; false when it is already there or the dock is full. */
    suspend fun addToDock(appKey: String): Boolean {
        var added = false
        context.velaStore.edit { prefs ->
            val current = decodeDock(prefs[KEY_DOCK])
            val grid = decodeGrid(prefs)
            if (appKey in dockAppKeys(current) || current.size >= grid.dock) return@edit
            prefs[KEY_DOCK] = encodeDock(current + newDockSlot(current, appKey))
            added = true
        }
        return added
    }

    /**
     * Takes an app out of the dock, whether it sits there as a shortcut or inside a dock folder. A
     * folder left with nothing in it leaves too.
     */
    suspend fun removeFromDock(appKey: String) {
        context.velaStore.edit { prefs ->
            prefs[KEY_DOCK] = encodeDock(
                decodeDock(prefs[KEY_DOCK]).mapNotNull { slot ->
                    val folder = slot.folder
                    when {
                        slot.appKey == appKey -> null
                        folder == null || appKey !in folder.appKeys -> slot
                        else -> {
                            val remaining = folder.appKeys.filterNot { it == appKey }
                            if (remaining.isEmpty()) {
                                null
                            } else {
                                slot.copy(folder = folder.copy(appKeys = remaining))
                            }
                        }
                    }
                },
            )
        }
    }

    /**
     * Drops one dock slot onto another, folding the two into a folder (see [dockFold]). False, with
     * nothing changed, when they are more than a folder holds.
     */
    suspend fun foldDockSlots(draggedId: String, targetId: String): Boolean {
        var folded = false
        context.velaStore.edit { prefs ->
            val slots = decodeDock(prefs[KEY_DOCK])
            val next = dockFold(slots, draggedId, targetId)
            folded = next != slots
            if (folded) prefs[KEY_DOCK] = encodeDock(next)
        }
        return folded
    }

    /** Moves a dock slot one place left (-1) or right (+1), keeping the rest in order. */
    suspend fun moveDockSlot(id: String, delta: Int) {
        context.velaStore.edit { prefs ->
            val current = decodeDock(prefs[KEY_DOCK]).toMutableList()
            val index = current.indexOfFirst { it.id == id }
            val target = index + delta
            if (index < 0 || target !in current.indices) return@edit
            val moved = current.removeAt(index)
            current.add(target, moved)
            prefs[KEY_DOCK] = encodeDock(current)
        }
    }

    /** Changes the folder a dock slot holds; app shortcuts and other slots are untouched. */
    suspend fun updateDockFolder(id: String, transform: (HomeFolder) -> HomeFolder) {
        context.velaStore.edit { prefs ->
            prefs[KEY_DOCK] = encodeDock(
                decodeDock(prefs[KEY_DOCK]).map { slot ->
                    val folder = slot.folder
                    if (slot.id == id && folder != null) {
                        slot.copy(folder = transform(folder))
                    } else {
                        slot
                    }
                },
            )
        }
    }

    /** Removes a whole folder from the dock; the apps inside leave the dock with it. */
    suspend fun removeDockFolder(id: String) {
        context.velaStore.edit { prefs ->
            prefs[KEY_DOCK] = encodeDock(decodeDock(prefs[KEY_DOCK]).filterNot { it.id == id })
        }
    }

    suspend fun setFeedEnabled(enabled: Boolean) {
        context.velaStore.edit { prefs -> prefs[KEY_FEED_ENABLED] = enabled }
    }

    suspend fun setFeedLargeImages(large: Boolean) {
        context.velaStore.edit { prefs -> prefs[KEY_FEED_IMAGES] = large }
    }

    suspend fun setFeedTextSize(step: Int) {
        context.velaStore.edit { prefs -> prefs[KEY_FEED_TEXT_SIZE] = step.coerceIn(0, 4) }
    }

    suspend fun setFeedWidgetHeight(heightDp: Int) {
        context.velaStore.edit { prefs -> prefs[KEY_WIDGET_HEIGHT] = heightDp.coerceAtLeast(0) }
    }

    suspend fun setFeedWidgetFirst(first: Boolean) {
        context.velaStore.edit { prefs -> prefs[KEY_WIDGET_FIRST] = first }
    }

    suspend fun setFeedKeepDays(days: Int) {
        context.velaStore.edit { prefs -> prefs[KEY_FEED_KEEP] = days.coerceAtLeast(1) }
    }

    suspend fun setFeedRefreshMinutes(minutes: Int) {
        context.velaStore.edit { prefs -> prefs[KEY_FEED_REFRESH] = minutes.coerceAtLeast(0) }
    }

    suspend fun setFeedWifiOnly(wifiOnly: Boolean) {
        context.velaStore.edit { prefs -> prefs[KEY_FEED_WIFI] = wifiOnly }
    }

    suspend fun setNotificationDots(enabled: Boolean) {
        context.velaStore.edit { prefs -> prefs[KEY_DOTS] = enabled }
    }

    /**
     * Hands over the read and starred marks an earlier version kept here, and removes them, so
     * [app.vela.launcher.feed.FeedMarks] can hold them from now on. Null once they have moved.
     */
    suspend fun takeLegacyFeedMarks(): Pair<Set<String>, Set<String>>? {
        var taken: Pair<Set<String>, Set<String>>? = null
        context.velaStore.edit { prefs ->
            val starred = prefs[KEY_STARRED]
            val read = prefs[KEY_READ]
            if (starred == null && read == null) return@edit
            taken = starred.orEmpty() to read.orEmpty()
            prefs.remove(KEY_STARRED)
            prefs.remove(KEY_READ)
        }
        return taken
    }

    /** Stores the icon shape Wallpaper & style picked; empty goes back to the system's mask. */
    suspend fun setIconShape(key: String) {
        context.velaStore.edit { prefs -> prefs[KEY_ICON_SHAPE] = key }
    }

    suspend fun setAddNewApps(enabled: Boolean) {
        context.velaStore.edit { prefs -> prefs[KEY_ADD_NEW_APPS] = enabled }
    }

    suspend fun removeFeed(id: String) {
        context.velaStore.edit { prefs ->
            val raw = prefs[KEY_FEEDS]
            val current = if (raw == null) emptyList() else decodeFeeds(raw)
            prefs[KEY_FEEDS] = encodeFeeds(current.filterNot { it.id == id })
        }
    }

    internal companion object {
        const val SNAPSHOT_VERSION = 2

        val KEY_DOCK = stringPreferencesKey("dock_keys")
        val KEY_TABS = stringPreferencesKey("drawer_tabs")
        val KEY_FEEDS = stringPreferencesKey("feed_sources")
        val KEY_WIDGET_ID = intPreferencesKey("feed_widget_id")
        val KEY_ACTIVE_TAB = stringPreferencesKey("active_tab")
        val KEY_HOME = stringPreferencesKey("home_items")

        /** The desktop as it was found when it couldn't be read whole; see [saveHome]. */
        val KEY_HOME_DAMAGED = stringPreferencesKey("home_items_damaged")
        val KEY_GRID_COLUMNS = intPreferencesKey("grid_columns")
        val KEY_GRID_ROWS = intPreferencesKey("grid_rows")
        val KEY_GRID_DOCK = intPreferencesKey("grid_dock")
        val KEY_GRID_DRAWER = intPreferencesKey("grid_drawer_columns")
        val KEY_LABELS = stringPreferencesKey("app_labels")
        val KEY_HIDDEN = stringSetPreferencesKey("hidden_apps")
        val KEY_DOUBLE_TAP_LOCK = booleanPreferencesKey("double_tap_lock")
        val KEY_SWIPE_DOWN = booleanPreferencesKey("swipe_down_notifications")
        val KEY_ROTATE = booleanPreferencesKey("rotate_home")
        val KEY_HOME_LOCK = booleanPreferencesKey("home_lock")
        val KEY_HOME_LABELS = booleanPreferencesKey("show_home_labels")
        val KEY_PAGE_IDS = stringPreferencesKey("home_page_ids")
        val KEY_FIVE_COLUMNS = booleanPreferencesKey("five_column_default")
        val KEY_FEED_ENABLED = booleanPreferencesKey("feed_enabled")
        val KEY_FEED_IMAGES = booleanPreferencesKey("feed_large_images")
        val KEY_FEED_TEXT_SIZE = intPreferencesKey("feed_text_size")
        val KEY_FEED_REFRESH = intPreferencesKey("feed_refresh_minutes")
        val KEY_FEED_KEEP = intPreferencesKey("feed_keep_days")
        val KEY_WIDGET_HEIGHT = intPreferencesKey("feed_widget_height")
        val KEY_WIDGET_FIRST = booleanPreferencesKey("feed_widget_first")
        val KEY_FEED_WIFI = booleanPreferencesKey("feed_wifi_only")
        val KEY_DOTS = booleanPreferencesKey("notification_dots")
        val KEY_ADD_NEW_APPS = booleanPreferencesKey("add_new_apps")
        val KEY_ICON_SHAPE = stringPreferencesKey("icon_shape")
        val KEY_STARRED = stringSetPreferencesKey("feed_starred")
        val KEY_READ = stringSetPreferencesKey("feed_read")

        /** The backup in [raw]; null when it isn't one this version understands. */
        private fun backupOf(raw: String): JSONObject? {
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            // Version 1 stored the dock as a plain list of app keys; version 2 can also hold folders.
            return root.takeIf { it.optInt("version") in 1..SNAPSHOT_VERSION }
        }

        /**
         * A backup's read and starred marks, and its starred stories (none in one from before 0.3.11).
         * Null when [raw] is not a Vela backup this version understands.
         */
        fun backedUpFeed(raw: String): Pair<FeedMarkSets, List<FeedItem>>? {
            val root = backupOf(raw) ?: return null
            val marks = FeedMarkSets(starred = root.optStringSet("starred"), read = root.optStringSet("read"))
            return marks to root.optJSONArray("starredStories")?.let(::storiesFromJson).orEmpty()
        }

        private fun JSONObject.optStringSet(key: String): Set<String> {
            val array = optJSONArray(key) ?: return emptySet()
            return buildSet {
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }

        fun decodeSettings(prefs: Preferences): LauncherSettings = LauncherSettings(
            doubleTapLock = prefs[KEY_DOUBLE_TAP_LOCK] ?: true,
            swipeDownNotifications = prefs[KEY_SWIPE_DOWN] ?: true,
            rotateHome = prefs[KEY_ROTATE] ?: false,
            homeLock = prefs[KEY_HOME_LOCK] ?: false,
            showHomeLabels = prefs[KEY_HOME_LABELS] ?: true,
            addNewApps = prefs[KEY_ADD_NEW_APPS] ?: false,
            iconShape = prefs[KEY_ICON_SHAPE] ?: "",
            notificationDots = prefs[KEY_DOTS] ?: true,
            feedEnabled = prefs[KEY_FEED_ENABLED] ?: false,
            feedLargeImages = prefs[KEY_FEED_IMAGES] ?: false,
            feedTextSize = prefs[KEY_FEED_TEXT_SIZE] ?: 1,
            feedRefreshMinutes = prefs[KEY_FEED_REFRESH] ?: 180,
            feedWidgetHeight = prefs[KEY_WIDGET_HEIGHT] ?: 0,
            feedWidgetFirst = prefs[KEY_WIDGET_FIRST] ?: false,
            feedKeepDays = prefs[KEY_FEED_KEEP] ?: 30,
            feedWifiOnly = prefs[KEY_FEED_WIFI] ?: false,
            loaded = true,
        )

        /** How many pages [items] reach: one at least. */
        fun pagesUsed(items: List<HomeItem>): Int = (items.maxOfOrNull { it.page } ?: 0) + 1

        fun decodePageIds(raw: String?): List<Int> = raw?.split(',')?.mapNotNull(String::toIntOrNull).orEmpty()

        /**
         * The one way the desktop is saved: pages left with nothing on them go, and the rest close
         * up (see [withoutEmptyPages]). Returns the items as saved, in the order given. A saved desktop
         * that can't be read whole is put aside first, so that writing over it loses nothing for good.
         */
        fun MutablePreferences.saveHome(items: List<HomeItem>): List<HomeItem> {
            this[KEY_HOME]?.takeIf { it.isNotBlank() && !isWhole(it) }?.let { this[KEY_HOME_DAMAGED] = it }
            val tidy = withoutEmptyPages(items, decodePageIds(this[KEY_PAGE_IDS]))
            this[KEY_HOME] = encodeHome(tidy.items)
            this[KEY_PAGE_IDS] = tidy.ids.joinToString(",")
            return tidy.items
        }

        fun decodeLayout(prefs: Preferences): LayoutData {
            val home = decodeHome(prefs[KEY_HOME])
            return LayoutData(
                grid = decodeGrid(prefs),
                homeItems = home,
                pageIds = pageIdsFor(decodePageIds(prefs[KEY_PAGE_IDS]), pagesUsed(home)),
                dockSlots = decodeDock(prefs[KEY_DOCK]),
                dockSeeded = prefs[KEY_DOCK] != null,
                tabs = decodeTabs(prefs[KEY_TABS]),
                activeTabId = prefs[KEY_ACTIVE_TAB],
                labels = decodeLabels(prefs[KEY_LABELS]),
                hiddenKeys = prefs[KEY_HIDDEN] ?: emptySet(),
                feeds = prefs[KEY_FEEDS]?.let(::decodeFeeds).orEmpty(),
                feedWidgetId = prefs[KEY_WIDGET_ID] ?: AppWidgetManager.INVALID_APPWIDGET_ID,
                loaded = true,
            )
        }

        fun decodeGrid(prefs: Preferences): GridConfig = GridConfig(
            columns = (prefs[KEY_GRID_COLUMNS] ?: 5).coerceIn(GridConfig.Columns),
            rows = (prefs[KEY_GRID_ROWS] ?: 5).coerceIn(GridConfig.Rows),
            dock = (prefs[KEY_GRID_DOCK] ?: GridConfig.DefaultDock).coerceIn(GridConfig.Columns),
            drawerColumns = (prefs[KEY_GRID_DRAWER] ?: 5).coerceIn(GridConfig.Columns),
        )

        fun encodeLabels(labels: Map<String, String>): String {
            val obj = JSONObject()
            labels.forEach { (key, value) -> obj.put(key, value) }
            return obj.toString()
        }

        fun decodeLabels(raw: String?): Map<String, String> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(raw)
                buildMap {
                    obj.keys().forEach { key ->
                        obj.optString(key).takeIf { it.isNotBlank() }?.let { put(key, it) }
                    }
                }
            }.getOrElse { emptyMap() }
        }

        fun encodeHome(items: List<HomeItem>): String {
            val array = JSONArray()
            items.forEach { item ->
                array.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("kind", item.kind.name)
                        put("col", item.col)
                        put("row", item.row)
                        if (item.page > 0) put("page", item.page)
                        put("spanCols", item.spanCols)
                        put("spanRows", item.spanRows)
                        item.appKey?.let { put("appKey", it) }
                        if (item.appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                            put("widgetId", item.appWidgetId)
                        }
                        item.widgetProvider?.let { put("widgetProvider", it) }
                        item.shortcut?.let { shortcut ->
                            put(
                                "shortcut",
                                JSONObject().apply {
                                    put("id", shortcut.id)
                                    put("package", shortcut.packageName)
                                    shortcut.profileSerial?.let { put("profile", it) }
                                    put("label", shortcut.label)
                                },
                            )
                        }
                        item.folder?.let { folder ->
                            put(
                                "folder",
                                JSONObject().apply {
                                    put("name", folder.name)
                                    put("apps", JSONArray(folder.appKeys))
                                    put("smart", folder.smart)
                                },
                            )
                        }
                    },
                )
            }
            return array.toString()
        }

        private fun isWhole(raw: String): Boolean = runCatching { JSONArray(raw) }.isSuccess

        /** The items of a saved list, up to where it is damaged if it is. */
        private fun readableItems(raw: String): JSONArray = runCatching { JSONArray(raw) }.getOrElse {
            val items = JSONArray()
            runCatching {
                val rest = JSONTokener(raw)
                if (rest.nextClean() != '[') return@runCatching
                do {
                    items.put(rest.nextValue() as? JSONObject ?: return@runCatching)
                } while (rest.nextClean() == ',')
            }
            items
        }

        fun decodeHome(raw: String?): List<HomeItem> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = readableItems(raw)
                val out = ArrayList<HomeItem>(array.length())
                for (index in 0 until array.length()) {
                    val obj = array.optJSONObject(index) ?: continue
                    val id = obj.optString("id")
                    if (id.isBlank()) continue
                    val kind = runCatching { HomeItemKind.valueOf(obj.optString("kind")) }
                        .getOrDefault(HomeItemKind.APP)
                    val folder = obj.optJSONObject("folder")?.let { rawFolder ->
                        val apps = rawFolder.optJSONArray("apps")
                        val keys = ArrayList<String>()
                        if (apps != null) {
                            for (i in 0 until apps.length()) {
                                apps.optString(i).takeIf { it.isNotBlank() }?.let(keys::add)
                            }
                        }
                        HomeFolder(
                            name = rawFolder.optString("name").ifBlank { "Folder" },
                            appKeys = keys,
                            smart = rawFolder.optBoolean("smart"),
                        )
                    }
                    out += HomeItem(
                        id = id,
                        kind = kind,
                        col = obj.optInt("col"),
                        row = obj.optInt("row"),
                        page = obj.optInt("page", 0).coerceAtLeast(0),
                        appKey = obj.optString("appKey").takeIf { it.isNotBlank() },
                        folder = folder,
                        appWidgetId = obj.optInt(
                            "widgetId",
                            AppWidgetManager.INVALID_APPWIDGET_ID,
                        ),
                        spanCols = obj.optInt("spanCols", 1).coerceAtLeast(1),
                        spanRows = obj.optInt("spanRows", 1).coerceAtLeast(1),
                        shortcut = obj.optJSONObject("shortcut")?.let { raw ->
                            val shortcutId = raw.optString("id")
                            val pkg = raw.optString("package")
                            if (shortcutId.isBlank() || pkg.isBlank()) {
                                null
                            } else {
                                PinnedShortcut(
                                    id = shortcutId,
                                    packageName = pkg,
                                    profileSerial = if (raw.has("profile")) raw.optLong("profile") else null,
                                    label = raw.optString("label"),
                                )
                            }
                        },
                        widgetProvider = obj.optString("widgetProvider").takeIf { it.isNotBlank() },
                    )
                }
                // A shortcut whose details were lost cannot be shown or started.
                out.removeAll { it.kind == HomeItemKind.SHORTCUT && it.shortcut == null }
                out
            }.getOrElse { emptyList() }
        }

        fun encodeDock(slots: List<DockSlot>): String = dockToJson(slots).toString()

        /**
         * The dock as JSON: a bare string for an app shortcut (the version 1 shape) and an object
         * for a folder, so old backups and old builds still read the common case.
         */
        fun dockToJson(slots: List<DockSlot>): JSONArray {
            val array = JSONArray()
            slots.forEach { slot ->
                val folder = slot.folder
                if (folder == null) {
                    slot.appKey?.takeIf { it.isNotBlank() }?.let(array::put)
                } else {
                    array.put(
                        JSONObject().apply {
                            put("id", slot.id)
                            put("name", folder.name)
                            put("apps", JSONArray(folder.appKeys))
                            put("smart", folder.smart)
                        },
                    )
                }
            }
            return array
        }

        fun decodeDock(raw: String?): List<DockSlot> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching { dockFromJson(JSONArray(raw)) }.getOrElse { emptyList() }
        }

        fun dockFromJson(array: JSONArray?): List<DockSlot> {
            if (array == null) return emptyList()
            val slots = ArrayList<DockSlot>(array.length())
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index)
                if (obj == null) {
                    val key = array.optString(index)
                    if (key.isNotBlank()) slots += dockAppSlot(key)
                    continue
                }
                val apps = obj.optJSONArray("apps")
                val keys = ArrayList<String>()
                if (apps != null) {
                    for (i in 0 until apps.length()) {
                        apps.optString(i).takeIf { it.isNotBlank() }?.let(keys::add)
                    }
                }
                if (keys.isNotEmpty()) {
                    slots += DockSlot(
                        id = obj.optString("id").ifBlank { "folder:" + keys.first() },
                        folder = HomeFolder(
                            name = obj.optString("name").ifBlank { "Folder" },
                            appKeys = keys,
                            smart = obj.optBoolean("smart", false),
                        ),
                    )
                }
            }
            return slots
        }

        fun encodeTabs(tabs: List<DrawerTab>): String {
            val array = JSONArray()
            tabs.forEach { tab ->
                array.put(
                    JSONObject().apply {
                        put("id", tab.id)
                        put("name", tab.name)
                        put("apps", JSONArray(tab.appKeys.toList()))
                    },
                )
            }
            return array.toString()
        }

        fun decodeTabs(raw: String?): List<DrawerTab> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                buildList(array.length()) {
                    for (index in 0 until array.length()) {
                        val obj = array.optJSONObject(index) ?: continue
                        val id = obj.optString("id")
                        if (id.isNotBlank()) {
                            val name = obj.optString("name").ifBlank { "Tab" }
                            val apps = obj.optJSONArray("apps")
                            val keys = buildSet {
                                if (apps != null) {
                                    for (i in 0 until apps.length()) {
                                        // Older versions stored whole app keys; tabs now
                                        // remember the app, so they are read as tab keys.
                                        apps.optString(i).takeIf { it.isNotBlank() }
                                            ?.let { add(tabKeyOf(it)) }
                                    }
                                }
                            }
                            add(DrawerTab(id = id, name = name, appKeys = keys))
                        }
                    }
                }
            }.getOrElse { emptyList() }
        }

        fun encodeFeeds(feeds: List<FeedSource>): String {
            val array = JSONArray()
            feeds.forEach { feed ->
                array.put(
                    JSONObject().apply {
                        put("id", feed.id)
                        put("name", feed.name)
                        put("url", feed.url)
                        feed.folder?.let { folder -> put("folder", folder) }
                    },
                )
            }
            return array.toString()
        }

        fun decodeFeeds(raw: String): List<FeedSource> =
            runCatching {
                val array = JSONArray(raw)
                buildList(array.length()) {
                    for (index in 0 until array.length()) {
                        val obj = array.optJSONObject(index) ?: continue
                        val url = obj.optString("url")
                        if (url.isNotBlank()) {
                            add(
                                FeedSource(
                                    id = obj.optString("id").ifBlank { url },
                                    name = obj.optString("name").ifBlank { url },
                                    url = url,
                                    folder = obj.optString("folder").takeIf { it.isNotBlank() },
                                ),
                            )
                        }
                    }
                }
            }.getOrElse { emptyList() }
    }
}
