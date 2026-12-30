/**
 * Everything the home screen shows and every change it makes, kept out of the composables.
 *
 * The screen used to hold some sixty pieces of state and twenty-five separate readers of the
 * settings file in one function. This holds them instead: the saved settings and layout as two
 * snapshots, the installed apps and profiles, the feed and its read and starred marks, the Coming
 * up card, and the temporary unlock of a locked home screen. The screen reads these and calls the
 * actions below; anything worth telling the person comes back through [messages].
 */
package app.vela.launcher.ui

import kotlinx.coroutines.flow.drop
import android.app.AlarmManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.CalendarContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.vela.launcher.Graph
import app.vela.launcher.R
import app.vela.launcher.data.AgendaItem
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.AppShortcut
import app.vela.launcher.data.CellBlock
import app.vela.launcher.data.DefaultFeeds
import app.vela.launcher.data.DockSpot
import app.vela.launcher.data.DropResult
import app.vela.launcher.data.FeedItem
import app.vela.launcher.data.FeedMarkSets
import app.vela.launcher.data.FeedState
import app.vela.launcher.data.GridConfig
import app.vela.launcher.data.HomeItem
import app.vela.launcher.data.HomeFolder
import app.vela.launcher.data.HomeItemKind
import app.vela.launcher.data.InstalledApps
import app.vela.launcher.data.LauncherSettings
import app.vela.launcher.data.LayoutData
import app.vela.launcher.data.PinnedShortcut
import app.vela.launcher.data.Prefs
import app.vela.launcher.data.ProfileInfo
import app.vela.launcher.data.ProfileKind
import app.vela.launcher.data.dockAppKeys
import app.vela.launcher.data.dockDefaults
import app.vela.launcher.data.inNameOrder
import app.vela.launcher.data.overfillsFolder
import app.vela.launcher.data.profilesUsed
import app.vela.launcher.data.removeFolderApp
import app.vela.launcher.data.resolveHomeDrop
import app.vela.launcher.data.shortcutsToRepin
import app.vela.launcher.feed.FeedDiscovery
import app.vela.launcher.feed.FeedRefreshScheduler
import app.vela.launcher.feed.Opml
import app.vela.launcher.util.BackupArchive
import app.vela.launcher.util.LaunchSource
import app.vela.launcher.util.TextFiles
import app.vela.launcher.util.startShortcut
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The home screen's state and actions; see the file description. */
class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val context: Context get() = getApplication()
    private val graph = Graph.of(application)
    private val prefs: Prefs = graph.prefs

    /** Home settings' switches and numbers. */
    val settings: StateFlow<LauncherSettings> =
        prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, LauncherSettings())

    /** The desktop, dock, tabs, names and feeds. */
    val layout: StateFlow<LayoutData> =
        prefs.layout.stateIn(viewModelScope, SharingStarted.Eagerly, LayoutData())

    private val installedApps = MutableStateFlow<List<AppEntry>>(emptyList())

    /** Every launchable app by name, with the user's own names applied, Private Space included. */
    val apps: StateFlow<List<AppEntry>> = combine(installedApps, layout.map { it.labels }.distinctUntilChanged()) {
            list, labels ->
        if (labels.isEmpty()) return@combine list
        inNameOrder(list.map { app -> labels[app.key]?.let { app.copy(label = it) } ?: app })
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Apps by key, for the desktop and dock to look their tiles up. */
    val appsByKey: StateFlow<Map<String, AppEntry>> =
        apps.map { list -> list.associateBy { it.key } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _profiles = MutableStateFlow<List<ProfileInfo>>(emptyList())

    /** The phone's profiles: personal, work, Private Space, and whether each is paused or locked. */
    val profiles: StateFlow<List<ProfileInfo>> = _profiles.asStateFlow()

    private val _packagesRevision = MutableStateFlow(0)

    /** Goes up on every install, update or removal, so lists of widgets re-read their data. */
    val packagesRevision: StateFlow<Int> = _packagesRevision.asStateFlow()

    /** The feed's articles, loading state and per-feed errors. */
    val feed: StateFlow<FeedState> = graph.feedStore.state

    /** Read and starred marks. */
    val marks: StateFlow<FeedMarkSets> =
        graph.feedMarks.marks.stateIn(viewModelScope, SharingStarted.Eagerly, FeedMarkSets())

    private val _agenda = MutableStateFlow<List<AgendaItem>>(emptyList())

    /** The Coming up card: the next alarm and the coming week's events. */
    val agenda: StateFlow<List<AgendaItem>> = _agenda.asStateFlow()

    private val _hasCalendar = MutableStateFlow(graph.agenda.hasCalendarPermission())

    /** True once calendar access was granted. */
    val hasCalendar: StateFlow<Boolean> = _hasCalendar.asStateFlow()

    private val unlockedForNow = MutableStateFlow(false)

    /**
     * True while the home screen can't be changed: "Lock home screen" is on and it hasn't been
     * unlocked for this visit from an empty spot's menu.
     */
    val homeLocked: StateFlow<Boolean> = combine(settings, unlockedForNow) { s, unlocked ->
        s.homeLock && !unlocked
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _shortcutIcons = MutableStateFlow<Map<String, ImageBitmap?>>(emptyMap())

    /** Icons of the pinned shortcuts on the desktop, by desktop item id. */
    val shortcutIcons: StateFlow<Map<String, ImageBitmap?>> = _shortcutIcons.asStateFlow()

    private val _messages = MutableSharedFlow<UiText>(extraBufferCapacity = 8)

    /** Short messages for a toast: why a drop was refused, that a backup was saved. */
    val messages: SharedFlow<UiText> = _messages.asSharedFlow()

    /** Emitted when Home is pressed: true on the home screen itself, false coming back from an app. */
    val homePresses: SharedFlow<Boolean> = graph.homePresses

    /** Emitted when Vela's icon in an app list is opened while Vela already is the home app. */
    val settingsRequests: SharedFlow<Unit> = graph.settingsRequests

    /** Marks the settings request as handled, so a rebuilt home screen doesn't open them again. */
    fun settingsRequestHandled() = graph.settingsRequests.resetReplayCache()

    private val appWatcher: AutoCloseable
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Whether any of the feed is on screen, where the Coming up card is. */
    private var feedShown = false

    /** Whether Android has agreed to tell about calendar changes. */
    private var calendarWatched = false
    private var agendaLoad: Job? = null

    // Coming up follows calendar edits and alarm changes as they happen, as in Loom.
    private val calendarObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) = agendaChanged()
    }
    private val changeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED -> agendaChanged()
                Intent.ACTION_PROFILE_REMOVED -> {
                    // Known by its number from before: Android may already have forgotten it.
                    val user = intent.getParcelableExtra(Intent.EXTRA_USER, UserHandle::class.java)
                    val removed = _profiles.value.firstOrNull { it.user == user }?.serial
                    viewModelScope.launch { forgetGoneProfiles(setOfNotNull(removed)) }
                    reloadApps(newPackage = null)
                }
                // A work profile paused or resumed, Private Space locked or unlocked.
                else -> reloadApps(newPackage = null)
            }
        }
    }

    init {
        // Icons are drawn in the picked shape, so the list is drawn again whenever it changes,
        // and first once the saved choice is known.
        viewModelScope.launch {
            settings.first { it.loaded }
            IconShapes.select(settings.value.iconShape)
            IconShapes.current.collect { reloadApps(newPackage = null) }
        }
        appWatcher = graph.apps.watchChanges(
            // An uninstalled app's icons go with it, as in Loom, instead of lingering as
            // "Unavailable app". This is upkeep, not an edit, so a locked home screen allows it.
            onRemoved = { packageName, user ->
                val serial = graph.apps.serialFor(user)
                edit { forgetPackage(packageName, serial) }
            },
        ) { newPackage ->
            _packagesRevision.value++
            reloadApps(newPackage)
        }
        watchCalendar()
        val filter = IntentFilter().apply {
            addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
            addAction(Intent.ACTION_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_PROFILE_REMOVED)
        }
        runCatching { context.registerReceiver(changeReceiver, filter, Context.RECEIVER_NOT_EXPORTED) }

        viewModelScope.launch { graph.moveLegacyFeedMarks() }

        // Fill the dock the first time apps are known; a dock emptied later stays empty. Slots
        // that don't fit the dock any more move to the desktop rather than away.
        viewModelScope.launch {
            combine(apps, layout) { list, data -> list to data }.collect { (list, data) ->
                if (!data.loaded || list.isEmpty()) return@collect
                if (!data.dockSeeded) {
                    prefs.seedDock(dockDefaults(list.filter { !it.isManagedProfile }, data.grid.dock).map { it.key })
                } else if (data.dockSlots.size > data.grid.dock) {
                    prefs.fitDockToGrid()
                }
            }
        }

        edit { tidyPages() }

        // A profile can also have been removed while Vela wasn't running.
        viewModelScope.launch { forgetGoneProfiles() }

        // Pinned shortcuts' icons come from their apps, so they're asked again after any install.
        viewModelScope.launch {
            combine(
                layout.map { data -> data.homeItems.filter { it.shortcut != null } }.distinctUntilChanged(),
                packagesRevision,
                IconShapes.current,
            ) { items, _, _ -> items }.collect { items ->
                _shortcutIcons.value = items.associate { item ->
                    item.id to item.shortcut?.let { graph.apps.pinnedShortcutIcon(it) }
                }
            }
        }

        // A shortcut taken off the home screen is unpinned, so its app knows and can offer it again.
        viewModelScope.launch {
            var before: List<PinnedShortcut>? = null
            layout.filter { it.loaded }
                .map { data -> data.homeItems.mapNotNull { it.shortcut } }
                .distinctUntilChanged()
                .collect { now ->
                    before?.let { graph.apps.unpin(shortcutsToRepin(it, now)) }
                    before = now
                }
        }

        // The background refresh follows the feed switch, the interval and the Wi-Fi setting.
        viewModelScope.launch {
            settings.filter { it.loaded }
                .map { Triple(it.feedEnabled, it.feedRefreshMinutes, it.feedWifiOnly) }
                .distinctUntilChanged()
                .collect { (enabled, minutes, wifi) ->
                    FeedRefreshScheduler.schedule(context, if (enabled) minutes else 0, wifi)
                }
        }

        // The saved stories, once the feed is on: without it nobody sees them.
        viewModelScope.launch {
            val on = settings.first { it.loaded && it.feedEnabled }
            graph.moveLegacyFeedMarks()
            graph.feedStore.loadCached(on.feedKeepDays, graph.feedMarks.current().starred)
        }

        // Fetched here only after a change: a feed added or removed, or the feed switched on. As Vela
        // starts nothing is, since the person chose when news is fetched: on the schedule, which may
        // wait for Wi-Fi, and as the feed opens.
        viewModelScope.launch {
            combine(settings.filter { it.loaded }, layout.filter { it.loaded }) { s, l ->
                Triple(s.feedEnabled, l.feeds, s.feedKeepDays)
            }
                .distinctUntilChanged()
                .drop(1)
                .collect { (enabled, _, _) -> if (enabled) graph.refreshFeed(force = false) }
        }
    }

    override fun onCleared() {
        appWatcher.close()
        runCatching { context.contentResolver.unregisterContentObserver(calendarObserver) }
        runCatching { context.unregisterReceiver(changeReceiver) }
    }

    private fun say(id: Int, vararg args: Any) {
        _messages.tryEmit(UiText.Res(id, args.toList()))
    }

    /** Shows a message the screen worked out itself. */
    fun show(message: UiText) {
        _messages.tryEmit(message)
    }

    // ---- apps and profiles -------------------------------------------------------------------

    private fun reloadApps(newPackage: Pair<String, UserHandle>?) {
        viewModelScope.launch {
            _profiles.value = graph.apps.profiles()
            installedApps.value = graph.apps.load()
            if (newPackage != null) placeNewApp(newPackage.first, newPackage.second)
        }
    }

    /**
     * Takes away the icons of profiles that no longer exist: those Android just said it [removed], and
     * any other the desktop or dock still has something of.
     */
    private suspend fun forgetGoneProfiles(removed: Set<Long> = emptySet()) {
        val data = layout.first { it.loaded }
        val used = profilesUsed(data.homeItems, data.dockSlots)
        if (used.isEmpty()) return
        val gone = withContext(Dispatchers.IO) { graph.apps.goneProfiles(used) } + used.intersect(removed)
        if (gone.isNotEmpty()) prefs.forgetProfiles(gone)
    }

    /** "Add new apps to home screen": a fresh install gets an icon where there is room. */
    private suspend fun placeNewApp(packageName: String, user: UserHandle) {
        val s = settings.value
        if (!s.addNewApps || homeLocked.value) return
        val data = layout.value
        val placed = data.homeItems.flatMap { listOfNotNull(it.appKey) + it.folder?.appKeys.orEmpty() } +
            dockAppKeys(data.dockSlots)
        // Private Space apps stay in their own part of the drawer, as Android asks of launchers.
        installedApps.value
            .filter { it.packageName == packageName && it.user == user && it.profileKind != ProfileKind.PRIVATE }
            .filter { it.key !in placed }
            .take(1)
            .forEach { app -> prefs.addHomeAppAnywhere(app.key, preferredPage = 0) }
    }

    /** Starts a pinned shortcut from the desktop; says so when its app no longer offers it. */
    fun launchPinned(item: HomeItem, source: LaunchSource?) {
        val shortcut = item.shortcut ?: return
        val user = graph.apps.userForSerial(shortcut.profileSerial)
        if (user == null || !startShortcut(context, shortcut.packageName, shortcut.id, user, source)) {
            say(R.string.msg_shortcut_gone)
        }
    }

    /** The shortcuts an app publishes, for its long-press menu. */
    suspend fun shortcuts(app: AppEntry): List<AppShortcut> = graph.apps.shortcuts(app)

    /**
     * Pauses or resumes work apps, or locks or unlocks Private Space. Unlocking Private Space
     * shows Android's own lock screen first; the drawer updates when Android says it changed.
     */
    fun setProfilePaused(profile: ProfileInfo, paused: Boolean) {
        if (!graph.apps.setProfilePaused(profile.user, paused)) {
            say(R.string.msg_profile_refused)
        }
    }

    // ---- home lock ---------------------------------------------------------------------------

    /** Turns "Lock home screen" on or off; either way any temporary unlock ends. */
    fun setHomeLock(enabled: Boolean) {
        unlockedForNow.value = false
        viewModelScope.launch { prefs.setHomeLock(enabled) }
    }

    /** Unlocks the home screen until the person leaves it. */
    fun unlockForNow() {
        unlockedForNow.value = true
    }

    /** Called when home is left or the screen goes off: a temporary unlock ends there. */
    fun onLeftHome() {
        unlockedForNow.value = false
    }

    /** True, with a message, when the layout is locked and a change must be refused. */
    fun refuseWhenLocked(): Boolean {
        if (homeLocked.value) say(R.string.msg_home_locked)
        return homeLocked.value
    }

    // ---- settings ----------------------------------------------------------------------------

    /** Runs a settings change in the ViewModel's scope, so it finishes even if the screen goes. */
    fun edit(change: suspend Prefs.() -> Unit) {
        viewModelScope.launch { prefs.change() }
    }

    /** Gives a new install the grid its screen works out to; later grids are the user's. */
    fun ensureDefaultGrid(widthDp: Int, heightDp: Int, smallestWidthDp: Int) {
        edit { ensureDefaultGrid(widthDp, heightDp, smallestWidthDp) }
    }

    fun setGrid(grid: GridConfig) {
        edit { setGrid(grid) }
    }

    // ---- desktop -----------------------------------------------------------------------------

    /** A tile was dragged to (col, row) of [page]: move it there or fold it into what is there. */
    fun dropHomeItem(id: String, col: Int, row: Int, page: Int) {
        if (refuseWhenLocked()) return
        val grid = layout.value.grid
        viewModelScope.launch {
            var refusal: Int? = null
            prefs.updateHome { list ->
                val next = resolveHomeDrop(list, id, col, row, grid.columns, grid.rows, page)
                refusal = when {
                    next != list -> null
                    overfillsFolder(list, id, col, row, page) -> R.string.msg_folder_full
                    list.any { it.id == id && it.kind == HomeItemKind.WIDGET } -> R.string.msg_widget_no_room
                    else -> R.string.msg_space_taken
                }
                next
            }
            refusal?.let { say(it) }
        }
    }

    /** Removes a desktop tile. A widget's host id is released by the caller, which owns the host. */
    fun removeHomeItem(id: String) {
        if (refuseWhenLocked()) return
        edit { updateHome { list -> list.filterNot { it.id == id } } }
    }

    /** An app dragged out of the drawer onto a desktop cell. */
    fun dropAppFromDrawer(app: AppEntry, page: Int, col: Int, row: Int, onLanded: () -> Unit) {
        if (refuseWhenLocked()) return
        viewModelScope.launch {
            if (prefs.addHomeAppAt(app.key, page, col, row)) onLanded() else say(R.string.msg_space_taken)
        }
    }

    /** An app dragged out of the drawer onto the dock, or into a folder there. */
    fun dropAppOnDock(app: AppEntry, spot: DockSpot, onLanded: () -> Unit) {
        if (refuseWhenLocked()) return
        viewModelScope.launch {
            val result = prefs.addToDockAt(app.key, spot)
            if (result == DropResult.Landed) onLanded() else explain(result, folder = spot.foldInto != null)
        }
    }

    /** "Add to home" from an app's menu: wherever there is room. Calls [onPage] with the page. */
    fun addToHome(app: AppEntry, preferredPage: Int, onPage: (Int) -> Unit) {
        if (refuseWhenLocked()) return
        viewModelScope.launch { onPage(prefs.addHomeAppAnywhere(app.key, preferredPage)) }
    }

    fun moveItemToPage(id: String, page: Int) {
        if (refuseWhenLocked()) return
        viewModelScope.launch {
            if (!prefs.moveHomeItemToPage(id, page)) say(R.string.msg_page_full)
        }
    }

    /** Makes a widget fill [block]; refused with a message when the space it needs is taken. */
    fun resizeWidget(id: String, block: CellBlock) {
        if (refuseWhenLocked()) return
        viewModelScope.launch {
            if (!prefs.resizeHomeItem(id, block)) say(R.string.msg_widget_no_room_resize)
        }
    }

    fun setHomeFolderSmart(id: String, smart: Boolean) {
        if (refuseWhenLocked()) return
        edit { updateHomeFolder(id) { it.copy(smart = smart) } }
    }

    fun renameHomeFolder(id: String, name: String) {
        if (refuseWhenLocked()) return
        edit { updateHomeFolder(id) { it.copy(name = name) } }
    }

    /**
     * Saves a folder's apps in a new order, after one was dragged to another place inside it. A
     * folder on the desktop, or in the dock when [inDock]; only apps it already holds are kept.
     */
    fun reorderFolder(id: String, inDock: Boolean, appKeys: List<String>) {
        if (refuseWhenLocked()) return
        val reorder: (HomeFolder) -> HomeFolder = { folder ->
            val ordered = appKeys.filter { it in folder.appKeys }
            folder.copy(appKeys = ordered + folder.appKeys.filterNot { it in ordered })
        }
        edit { if (inDock) updateDockFolder(id, reorder) else updateHomeFolder(id, reorder) }
    }

    /** Moves an app dragged out of an open folder onto a desktop cell; see [Prefs.moveFolderAppToHome]. */
    fun moveFolderAppToHome(folderId: String, fromDock: Boolean, app: AppEntry, page: Int, col: Int, row: Int) {
        if (refuseWhenLocked()) return
        viewModelScope.launch {
            if (!prefs.moveFolderAppToHome(folderId, fromDock, app.key, page, col, row)) say(R.string.msg_space_taken)
        }
    }

    fun removeAppFromHomeFolder(id: String, appKey: String) {
        if (refuseWhenLocked()) return
        edit { updateHome { list -> removeFolderApp(list, id, appKey) } }
    }

    // ---- dock --------------------------------------------------------------------------------

    fun moveDockSlotTo(from: String, to: String) {
        if (refuseWhenLocked()) return
        edit { moveDockSlotTo(from, to) }
    }

    fun foldDockSlots(dragged: String, target: String) {
        if (refuseWhenLocked()) return
        viewModelScope.launch {
            if (!prefs.foldDockSlots(dragged, target)) say(R.string.msg_folder_full)
        }
    }

    fun moveDockSlot(id: String, delta: Int) {
        if (refuseWhenLocked()) return
        edit { moveDockSlot(id, delta) }
    }

    fun updateDockFolder(id: String, transform: (HomeFolder) -> HomeFolder) {
        if (refuseWhenLocked()) return
        edit { updateDockFolder(id, transform) }
    }

    fun removeDockFolder(id: String) {
        if (refuseWhenLocked()) return
        edit { removeDockFolder(id) }
    }

    fun removeFromDock(appKey: String) {
        if (refuseWhenLocked()) return
        edit { removeFromDock(appKey) }
    }

    fun toggleDock(app: AppEntry) {
        if (refuseWhenLocked()) return
        viewModelScope.launch {
            if (app.key in dockAppKeys(layout.value.dockSlots)) {
                prefs.removeFromDock(app.key)
            } else if (!prefs.addToDock(app.key)) {
                say(R.string.msg_dock_full, layout.value.grid.dock)
            }
        }
    }

    fun moveDockToHome(slotId: String, page: Int, col: Int, row: Int) {
        if (refuseWhenLocked()) return
        viewModelScope.launch {
            if (prefs.moveDockSlotToHome(slotId, page, col, row) != DropResult.Landed) {
                say(R.string.msg_spot_no_room)
            }
        }
    }

    fun foldHomeIntoDock(itemId: String, slotId: String) {
        if (refuseWhenLocked()) return
        viewModelScope.launch { explain(prefs.foldHomeItemIntoDockSlot(itemId, slotId), folder = true) }
    }

    fun moveHomeToDock(itemId: String, index: Int) {
        if (refuseWhenLocked()) return
        viewModelScope.launch { explain(prefs.moveHomeItemToDock(itemId, index), folder = false) }
    }

    private fun explain(result: DropResult, folder: Boolean) {
        when (result) {
            DropResult.Landed -> Unit
            DropResult.Unsupported -> say(R.string.msg_not_in_dock)
            DropResult.AlreadyInDock -> say(R.string.msg_already_in_dock)
            DropResult.NoRoom -> if (folder) {
                say(R.string.msg_folder_full)
            } else {
                say(R.string.msg_dock_full, layout.value.grid.dock)
            }
        }
    }

    // ---- drawer ------------------------------------------------------------------------------

    fun selectTab(id: String?) {
        edit { setActiveTabId(id) }
    }

    fun addTab(name: String, select: Boolean) {
        viewModelScope.launch {
            val id = prefs.addTab(name)
            if (select) prefs.setActiveTabId(id)
        }
    }

    /** Saves the drawer tabs in a new order, from the tab settings screen. */
    fun reorderTabs(ids: List<String>) {
        edit { reorderTabs(ids) }
    }

    fun renameTab(id: String, name: String) {
        edit { renameTab(id, name) }
    }

    fun deleteTab(id: String) {
        viewModelScope.launch {
            prefs.deleteTab(id)
            if (layout.value.activeTabId == id) prefs.setActiveTabId(null)
        }
    }

    fun toggleTab(tabId: String, tabKey: String) {
        edit { toggleApp(tabId, tabKey) }
    }

    fun setLabel(app: AppEntry, name: String?) {
        edit { setLabel(app.key, name) }
    }

    fun setHidden(app: AppEntry, hidden: Boolean) {
        edit { setHidden(app.key, hidden) }
    }

    // ---- feed --------------------------------------------------------------------------------

    /** The feed panel opened: fetch if it's due. */
    fun onFeedOpened() {
        viewModelScope.launch { graph.refreshFeed(force = false) }
    }

    /**
     * The feed came into view, from the first bit of it, or went out of view. Coming up is brought up
     * to date as it comes in; while it can't be seen, changes to the calendar are left alone.
     */
    fun onFeedShown(shown: Boolean) {
        feedShown = shown
        if (shown) {
            _hasCalendar.value = graph.agenda.hasCalendarPermission()
            // Access may have been given in Android's settings.
            watchCalendar()
            reloadAgenda()
        } else {
            agendaLoad?.cancel()
        }
    }

    /** Pull to refresh, or the refresh button. */
    fun refreshFeed() {
        reloadAgenda()
        viewModelScope.launch { graph.refreshFeed(force = true) }
    }

    fun onCalendarPermission(granted: Boolean) {
        _hasCalendar.value = granted
        if (granted) {
            watchCalendar()
            reloadAgenda()
        }
    }

    /** Has Android tell about calendar changes. It refuses until calendar access is given, so this is tried again then. */
    private fun watchCalendar() {
        if (calendarWatched || !graph.agenda.hasCalendarPermission()) return
        calendarWatched = runCatching {
            context.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, calendarObserver)
        }.isSuccess
    }

    /** The calendar or the next alarm changed. A sync reports dozens of changes, so this waits for a pause. */
    private fun agendaChanged() {
        if (feedShown) reloadAgenda(afterMillis = AGENDA_SETTLE_MILLIS)
    }

    private fun reloadAgenda(afterMillis: Long = 0) {
        agendaLoad?.cancel()
        agendaLoad = viewModelScope.launch {
            delay(afterMillis)
            _agenda.value = graph.agenda.load()
        }
    }

    fun setStarred(item: FeedItem, starred: Boolean) {
        viewModelScope.launch { graph.feedMarks.setStarred(item.id, starred) }
    }

    fun setRead(item: FeedItem, read: Boolean) {
        viewModelScope.launch { graph.feedMarks.setRead(item.id, read) }
    }

    fun setFeedWidget(id: Int) {
        edit {
            setWidgetId(id)
            // A new widget starts at its own height, not the last widget's.
            setFeedWidgetHeight(0)
        }
    }

    /** Adds a feed; the address may be a website, in which case the feed it advertises is used. */
    fun addFeed(name: String, url: String, folder: String?) {
        viewModelScope.launch {
            val resolved = FeedDiscovery.resolve(url)
            prefs.addFeed(name, resolved, folder)
            if (resolved != url) say(R.string.msg_feed_found, Uri.parse(resolved).host ?: resolved)
        }
    }

    fun removeFeed(id: String) {
        edit { removeFeed(id) }
    }

    fun renameFeed(id: String, name: String) {
        edit { renameFeed(id, name) }
    }

    /** A story's whole text as its feed gives it, for when its web page can't be read. */
    suspend fun feedText(item: FeedItem): String? {
        val source = layout.value.feeds.firstOrNull { it.id == item.sourceId } ?: return null
        return graph.feedStore.fullText(source, item)
    }

    fun setFeedFolder(id: String, folder: String?) {
        edit { setFeedFolder(id, folder) }
    }

    fun restoreDefaultFeeds() {
        val merged = (layout.value.feeds + DefaultFeeds.sources).distinctBy { it.url }
        edit { setFeeds(merged) }
    }

    fun importOpml(uri: Uri) {
        viewModelScope.launch {
            // Any file can be picked, and one that isn't a feed list can't be read as one.
            val imported = TextFiles.read(context, uri).mapCatching { withContext(Dispatchers.Default) { Opml.read(it) } }.getOrDefault(emptyList())
            if (imported.isEmpty()) {
                say(R.string.msg_opml_empty)
            } else {
                prefs.setFeeds((layout.value.feeds + imported).distinctBy { it.url })
                _messages.tryEmit(UiText.Plural(R.plurals.msg_feeds_imported, imported.size))
            }
        }
    }

    fun exportOpml(uri: Uri) {
        viewModelScope.launch {
            val feeds = layout.value.feeds
            if (TextFiles.write(context, uri, Opml.write(feeds)).isSuccess) {
                _messages.tryEmit(UiText.Plural(R.plurals.msg_feeds_exported, feeds.size))
            } else {
                say(R.string.msg_opml_export_failed)
            }
        }
    }

    // ---- backup ------------------------------------------------------------------------------

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val marks = graph.feedMarks.current()
            val payload = prefs.exportSnapshot(marks, graph.feedStore.stories(marks.starred))
            val saved = BackupArchive.write(context, uri, payload)
            say(if (saved.isSuccess) R.string.msg_backup_saved else R.string.msg_backup_failed)
        }
    }

    /**
     * Restores a backup. [releaseWidgets] lets the screen free the widgets placed now, since the
     * backup's widgets come back as placeholders to set up again.
     */
    fun importBackup(uri: Uri, releaseWidgets: (List<Int>) -> Unit) {
        viewModelScope.launch {
            val raw = BackupArchive.read(context, uri).getOrNull()
            val before = layout.value
            val installed = InstalledApps(
                keys = installedApps.value.map { it.key }.toSet(),
                shutProfiles = _profiles.value.filter { it.paused }.mapNotNull { it.serial }.toSet(),
            )
            val feed = raw?.let(Prefs::backedUpFeed)
            if (raw == null || feed == null) {
                say(R.string.msg_backup_not_vela)
                return@launch
            }
            // Before the feeds: they are fetched as soon as they are there, and what isn't starred by
            // then and belongs to none of them goes.
            graph.feedMarks.replace(feed.first)
            graph.feedStore.restore(feed.second)
            prefs.importSnapshot(raw, installed)
            releaseWidgets(
                before.homeItems.map { it.appWidgetId }.filter { it > 0 } +
                    listOf(before.feedWidgetId).filter { it > 0 },
            )
            say(R.string.msg_backup_restored)
        }
    }

    /** A placeholder widget from a backup has been set up again with a fresh [appWidgetId]. */
    fun fillWidgetPlaceholder(itemId: String, appWidgetId: Int) {
        edit { updateHome { list -> list.map { if (it.id == itemId) it.copy(appWidgetId = appWidgetId) else it } } }
    }

    /** Makes placeholders of the widgets with these item [ids], which no longer exist on this phone. */
    fun unsetWidgets(ids: Set<String>) {
        edit {
            updateHome { list ->
                list.map { if (it.id in ids) it.copy(appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID) else it }
            }
        }
    }

    /** Puts a widget on the desktop; see [Prefs.placeHomeWidget]. */
    suspend fun placeHomeWidget(
        appWidgetId: Int,
        provider: String,
        page: Int,
        cols: Int,
        rows: Int,
        near: Pair<Int, Int>?,
    ): String? = prefs.placeHomeWidget(appWidgetId, page, cols, rows, provider, near)

    private companion object {
        /** How long the calendar has to be quiet before Coming up is read again. */
        const val AGENDA_SETTLE_MILLIS = 500L
    }
}
