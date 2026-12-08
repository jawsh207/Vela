package app.vela.launcher.ui

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.ActivityInfo
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.vela.launcher.Graph
import app.vela.launcher.VelaAccessibilityService
import app.vela.launcher.VelaNotificationListener
import app.vela.launcher.data.AgendaItem
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.AppShortcut
import app.vela.launcher.data.DockSlot
import app.vela.launcher.data.DrawerTab
import app.vela.launcher.data.DropResult
import app.vela.launcher.data.FeedItem
import app.vela.launcher.data.FeedSource
import app.vela.launcher.data.GridConfig
import app.vela.launcher.data.HomeItem
import app.vela.launcher.data.HomeItemKind
import app.vela.launcher.data.dockAppKeys
import app.vela.launcher.data.dockDefaults
import app.vela.launcher.data.firstFreeCell
import app.vela.launcher.data.removeFolderApp
import app.vela.launcher.data.resolveHomeDrop
import app.vela.launcher.feed.FeedDiscovery
import app.vela.launcher.feed.FeedRefreshScheduler
import app.vela.launcher.feed.Opml
import app.vela.launcher.ui.theme.VelaTheme
import app.vela.launcher.util.BackupArchive
import app.vela.launcher.util.TextFiles
import app.vela.launcher.util.hostOf
import app.vela.launcher.util.isDefaultHome
import app.vela.launcher.util.requestDefaultHome
import app.vela.launcher.util.launchApp
import app.vela.launcher.util.launchShortcut
import app.vela.launcher.util.openAppInfo
import app.vela.launcher.util.openExternal
import app.vela.launcher.util.openWallpaperPicker
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class Overlay { NONE, TABS, SOURCES, SETTINGS }

/** Where a widget that is being bound should end up. */
private sealed interface WidgetTarget {
    data object Feed : WidgetTarget
    data object Home : WidgetTarget
}

private const val WIDGET_HOST_ID = 0x56454C41

/**
 * How much of the drawer must still be showing for a downward pull to be forgiven as a nudge
 * rather than taken as a close: a couple of percent, so any deliberate drag closes it.
 */
private const val DrawerAtRestFraction = 0.98f

/**
 * The drawer's slide, held in one place: how much of it is on screen, 0 shut to 1 fully open, and
 * the one thing both gestures that move it write to.
 *
 * A finger moves it in pixels and this does the conversion, so neither gesture needs to know where
 * the other left off or carry a starting fraction of its own: every drag simply carries on from the
 * fraction the drawer already has, and every drag ends by settling it. That is what keeps an
 * interrupted or overlapping gesture from stranding the drawer part way.
 */
private class DrawerSlide(private val scope: CoroutineScope) {
    /** 0 shut, 1 fully open. The only state that decides where the drawer is. */
    var fraction by mutableFloatStateOf(0f)
        private set

    /** True while the drawer is open or on its way open; false while it is on its way out. */
    var isOpen by mutableStateOf(false)
        private set

    /** True from a drag's first movement until that drag has settled the drawer. */
    private var dragging = false

    /** Where the drawer was when a finger took it: tells a nudge from a pull that caught a close. */
    private var dragStart = 0f
    private var job: Job? = null

    /** A finger moved the drawer by [dropPx] vertical pixels on a [heightPx] tall screen. */
    fun drag(dropPx: Float, heightPx: Float) {
        if (!dragging) {
            dragging = true
            dragStart = fraction
            // The finger owns the position now: stop the slide that was still running.
            job?.cancel()
        }
        fraction = (fraction - dropPx / heightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    }

    /** The finger left at [velocityY] px/s, downward positive: finish open or shut from here. */
    fun endDrag(velocityY: Float) {
        if (!dragging) return
        val from = fraction
        val keepOpen = when {
            // An open drawer stays unless it was pulled away or flicked down.
            isOpen -> from > DrawerAtRestFraction && velocityY < 900f
            // An opening gesture from shut needs a twelfth of the screen, as it always has.
            dragStart <= 0.002f -> from > 0.12f
            // A drag that caught the drawer on its way out opens it only by dragging it back up.
            else -> from > DrawerAtRestFraction || (from > dragStart && from > 0.12f)
        }
        settle(keepOpen)
    }

    /** Slide fully open from wherever it is. */
    fun open() = settle(true)

    /** Slide fully shut from wherever it is. */
    fun close() = settle(false)

    private fun settle(targetOpen: Boolean) {
        val from = fraction
        dragging = false
        isOpen = targetOpen
        job?.cancel()
        job = scope.launch {
            animate(
                initialValue = from,
                targetValue = if (targetOpen) 1f else 0f,
                animationSpec = if (targetOpen) {
                    // Critically damped: an overshoot would read as a bounce at the top of the slide.
                    spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)
                } else {
                    tween(220)
                },
            ) { value, _ -> fraction = value }
        }
    }
}

/** Loom's five reader text sizes. */
private val FEED_TEXT_SCALES = listOf(0.9f, 1f, 1.15f, 1.3f, 1.5f)

/**
 * Root of the launcher UI. Owns the panel states (which sheet is open, how far the feed has been
 * dragged) and the widget host, and wires the data layer to the screens.
 */
@Composable
fun LauncherScreen(graph: Graph) {
    VelaTheme {
        LauncherContent(graph)
    }
}

@Composable
private fun LauncherContent(graph: Graph) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val configuration = LocalConfiguration.current
    val scope = rememberCoroutineScope()

    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    var tabs by remember { mutableStateOf<List<DrawerTab>>(emptyList()) }
    var sources by remember { mutableStateOf<List<FeedSource>>(emptyList()) }
    var activeTabId by remember { mutableStateOf<String?>(null) }
    var widgetId by remember { mutableStateOf(AppWidgetManager.INVALID_APPWIDGET_ID) }
    var widgetError by remember { mutableStateOf<String?>(null) }
    var homeItems by remember { mutableStateOf<List<HomeItem>>(emptyList()) }
    var homePages by remember { mutableStateOf(1) }
    var dockSlots by remember { mutableStateOf<List<DockSlot>>(emptyList()) }
    var currentPage by remember { mutableStateOf(0) }

    var grid by remember { mutableStateOf(GridConfig()) }
    var labels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var hiddenKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var doubleTapLock by remember { mutableStateOf(true) }
    var swipeDownNotifications by remember { mutableStateOf(true) }
    var rotateHome by remember { mutableStateOf(false) }
    var showHomeLabels by remember { mutableStateOf(true) }
    var feedEnabled by remember { mutableStateOf(false) }
    var feedLargeImages by remember { mutableStateOf(false) }
    var feedTextSize by remember { mutableStateOf(1) }
    var feedRefreshMinutes by remember { mutableStateOf(180) }
    var feedWidgetHeight by remember { mutableStateOf(0) }
    var feedWidgetFirst by remember { mutableStateOf(false) }
    var feedKeepDays by remember { mutableStateOf(30) }
    var feedWifiOnly by remember { mutableStateOf(false) }
    var notificationDots by remember { mutableStateOf(true) }
    var notificationAccess by remember {
        mutableStateOf(VelaNotificationListener.isEnabled(context))
    }
    var showHomePrompt by remember { mutableStateOf(false) }
    var starredArticles by remember { mutableStateOf<Set<String>>(emptySet()) }
    var readArticles by remember { mutableStateOf<Set<String>>(emptySet()) }
    // "Lock home screen" from Home settings, kept across restarts, and a temporary unlock from an
    // empty spot's menu that ends as soon as you leave home or turn the screen off (Loom's rule).
    var homeLockEnabled by remember { mutableStateOf(false) }
    var unlockedForNow by remember { mutableStateOf(false) }
    val homeLocked = homeLockEnabled && !unlockedForNow
    var accessibilityEnabled by remember { mutableStateOf(VelaAccessibilityService.isEnabled) }

    // The drawer's slide, 0 shut to 1 open: the one place its position lives, whichever gesture
    // moved it and whichever direction it went.
    val drawer = remember(scope) { DrawerSlide(scope) }
    var drawerDrag by remember { mutableStateOf<DrawerDrag?>(null) }
    var externalDropCell by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // The dock's bounds, so an upward swipe that starts on it is not taken for the drawer's.
    var dockBounds by remember { mutableStateOf(Rect.Zero) }
    // The drawer slides away while one of its shortcuts is being carried to the desktop, but stays
    // composed so the gesture that started on its tile keeps receiving moves.
    val drawerSlide by animateFloatAsState(
        targetValue = if (drawerDrag != null) 1f else 0f,
        animationSpec = tween(150),
        label = "drawerSlide",
    )
    val ghostHalfPx = with(LocalDensity.current) { 28.dp.toPx() }
    var feedOpen by remember { mutableStateOf(false) }
    var readerArticle by remember { mutableStateOf<FeedItem?>(null) }
    var overlay by remember { mutableStateOf(Overlay.NONE) }
    // Drawer tabs and feed sources open from inside Home settings; backing out returns there.
    var overlayReturnsToSettings by remember { mutableStateOf(false) }
    var appSheetTarget by remember { mutableStateOf<AppEntry?>(null) }
    var dockSheetTarget by remember { mutableStateOf<DockSlot?>(null) }
    var renamingApp by remember { mutableStateOf<AppEntry?>(null) }
    var widgetPickerTarget by remember { mutableStateOf<WidgetTarget?>(null) }
    var folderTargetId by remember { mutableStateOf<String?>(null) }
    var dockFolderId by remember { mutableStateOf<String?>(null) }
    var itemMenuId by remember { mutableStateOf<String?>(null) }
    var drawerShortcuts by remember { mutableStateOf<List<AppShortcut>>(emptyList()) }
    var tileShortcuts by remember { mutableStateOf<List<AppShortcut>>(emptyList()) }
    var homeMenuOpen by remember { mutableStateOf(false) }

    var agenda by remember { mutableStateOf<List<AgendaItem>>(emptyList()) }
    var hasCalendar by remember { mutableStateOf(graph.agenda.hasCalendarPermission()) }
    // Bumped on every install, update or removal, so screens that list apps re-read their data.
    var packagesRevision by remember { mutableIntStateOf(0) }

    val feedAnim = remember { Animatable(0f) }
    val feedDrag = remember { mutableStateOf<Float?>(null) }
    val feedState by graph.feedStore.state.collectAsState()
    val notifiedPackages by VelaNotificationListener.packages.collectAsState()

    val displayApps = remember(apps, labels) {
        apps.map { app -> labels[app.key]?.let { app.copy(label = it) } ?: app }
    }
    val appsByKey = remember(displayApps) { displayApps.associateBy { it.key } }
    val tileMenuApp = itemMenuId?.let { id ->
        homeItems.firstOrNull { it.id == id }?.appKey?.let(appsByKey::get)
    }
    val pageCount = maxOf(homePages, (homeItems.maxOfOrNull { it.page } ?: 0) + 1)

    // ---- data -------------------------------------------------------------------------------
    LaunchedEffect(graph) { apps = graph.apps.load() }
    // A launcher has to show an app the moment it is installed. The system reports every install,
    // removal, update and profile change here; the whole list is reloaded from scratch each time,
    // so the drawer, the dock and the widget picker never wait for a restart.
    DisposableEffect(graph) {
        val watcher = graph.apps.watchChanges {
            packagesRevision++
            scope.launch { apps = graph.apps.load(force = true) }
        }
        onDispose { watcher.close() }
    }
    LaunchedEffect(graph) { graph.prefs.tabs.collect { tabs = it } }
    LaunchedEffect(graph) { graph.prefs.feeds.collect { sources = it } }
    LaunchedEffect(graph) { graph.prefs.activeTabId.collect { activeTabId = it } }
    LaunchedEffect(graph) { graph.prefs.widgetId.collect { widgetId = it } }
    LaunchedEffect(graph) { graph.prefs.homeItems.collect { homeItems = it } }
    LaunchedEffect(graph) { graph.prefs.homePages.collect { homePages = it } }
    LaunchedEffect(graph) { graph.prefs.dockSlots.collect { dockSlots = it } }
    LaunchedEffect(displayApps, grid.dock, dockSlots) {
        if (dockSlots.isEmpty() && displayApps.isNotEmpty()) {
            graph.prefs.seedDock(dockDefaults(displayApps, grid.dock).map { it.key })
        } else if (dockSlots.size > grid.dock) {
            // A grid change already does this in the same step; this only catches a dock that got
            // out of step some other way, and moves the extra icons to the desktop, never away.
            graph.prefs.fitDockToGrid()
        }
    }
    LaunchedEffect(graph, configuration.screenWidthDp, configuration.screenHeightDp) {
        graph.prefs.ensureDefaultGrid(
            configuration.screenWidthDp,
            configuration.screenHeightDp,
            configuration.smallestScreenWidthDp,
        )
    }
    LaunchedEffect(graph) { graph.prefs.grid.collect { grid = it } }
    LaunchedEffect(graph) { graph.prefs.labels.collect { labels = it } }
    LaunchedEffect(graph) { graph.prefs.hiddenKeys.collect { hiddenKeys = it } }
    LaunchedEffect(graph) { graph.prefs.doubleTapLock.collect { doubleTapLock = it } }
    LaunchedEffect(graph) {
        graph.prefs.swipeDownNotifications.collect { swipeDownNotifications = it }
    }
    LaunchedEffect(graph) { graph.prefs.rotateHome.collect { rotateHome = it } }
    LaunchedEffect(graph) { graph.prefs.homeLock.collect { homeLockEnabled = it } }
    LaunchedEffect(graph) { graph.prefs.showHomeLabels.collect { showHomeLabels = it } }
    LaunchedEffect(graph) { graph.prefs.feedEnabled.collect { feedEnabled = it } }
    LaunchedEffect(graph) { graph.prefs.feedLargeImages.collect { feedLargeImages = it } }
    LaunchedEffect(graph) { graph.prefs.feedTextSize.collect { feedTextSize = it } }
    LaunchedEffect(graph) { graph.prefs.feedRefreshMinutes.collect { feedRefreshMinutes = it } }
    LaunchedEffect(graph) { graph.prefs.feedWidgetHeight.collect { feedWidgetHeight = it } }
    LaunchedEffect(graph) { graph.prefs.feedWidgetFirst.collect { feedWidgetFirst = it } }
    LaunchedEffect(graph) { graph.prefs.feedKeepDays.collect { feedKeepDays = it } }
    LaunchedEffect(graph) { graph.prefs.feedWifiOnly.collect { feedWifiOnly = it } }
    LaunchedEffect(graph) { graph.prefs.notificationDots.collect { notificationDots = it } }
    LaunchedEffect(graph) {
        graph.prefs.homePromptSeen.collect { seen ->
            showHomePrompt = !seen && !isDefaultHome(context)
        }
    }
    LaunchedEffect(overlay) {
        notificationAccess = VelaNotificationListener.isEnabled(context)
    }
    LaunchedEffect(feedKeepDays) {
        graph.feedStore.loadCached(feedKeepDays, graph.prefs.starredArticles.first())
    }
    LaunchedEffect(feedEnabled, feedRefreshMinutes, feedWifiOnly) {
        FeedRefreshScheduler.schedule(
            context,
            if (feedEnabled) feedRefreshMinutes else 0,
            feedWifiOnly,
        )
    }
    LaunchedEffect(appSheetTarget) {
        drawerShortcuts = appSheetTarget?.let { graph.apps.shortcuts(it) }.orEmpty()
    }
    LaunchedEffect(tileMenuApp) {
        tileShortcuts = tileMenuApp?.let { graph.apps.shortcuts(it) }.orEmpty()
    }
    LaunchedEffect(graph) { graph.prefs.starredArticles.collect { starredArticles = it } }
    LaunchedEffect(graph) { graph.prefs.readArticles.collect { readArticles = it } }
    // Fetching starts only once the user has switched the feed on, and repeats when it does.
    LaunchedEffect(feedEnabled, sources, feedKeepDays) {
        if (feedEnabled && sources.isNotEmpty()) {
            graph.feedStore.refresh(sources, keepDays = feedKeepDays, keep = starredArticles)
        }
    }
    // ---- window behaviour --------------------------------------------------------------------
    // Loom's rule: the home screen stays unlocked while you are here, and locks again as soon as
    // you leave it or turn the screen off.
    DisposableEffect(activity) {
        val owner = activity as? ComponentActivity
        if (owner == null) return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    accessibilityEnabled = VelaAccessibilityService.isEnabled
                }
                Lifecycle.Event.ON_PAUSE -> unlockedForNow = false
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(activity, rotateHome) {
        activity?.requestedOrientation = if (rotateHome) {
            ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    // ---- widgets ----------------------------------------------------------------------------
    val appWidgetManager = remember { AppWidgetManager.getInstance(context) }
    val widgetHost = remember { AppWidgetHost(context, WIDGET_HOST_ID) }
    DisposableEffect(widgetHost) {
        widgetHost.startListening()
        onDispose { widgetHost.stopListening() }
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    /**
     * How many grid cells a widget asks for, from its provider's minimum size against the cell size
     * HomeGrid gives this display — Loom's rule for laying a widget out at its own size instead of
     * a fixed card.
     */
    fun spanFor(info: AppWidgetProviderInfo): Pair<Int, Int> {
        val gap = 6f
        val cellWidth = ((configuration.screenWidthDp - 2 * 16 - gap * (grid.columns - 1)) /
            grid.columns).coerceAtLeast(24f)
        // HomeGrid gives every row an equal share of the desktop; the top bar, dots, dock and
        // paddings take roughly this much of the screen before the grid starts.
        val chrome = 200f
        val cellHeight = ((configuration.screenHeightDp - chrome - gap * (grid.rows - 1)) /
            grid.rows).coerceAtLeast(cellWidth + 18f)
        val cols = ceil((info.minWidth + gap) / (cellWidth + gap)).toInt()
            .coerceIn(1, grid.columns)
        val rows = ceil((info.minHeight + gap) / (cellHeight + gap)).toInt()
            .coerceIn(1, grid.rows)
        return cols to rows
    }

    fun applyWidget(target: WidgetTarget, id: Int, info: AppWidgetProviderInfo) {
        when (target) {
            WidgetTarget.Feed -> {
                widgetId = id
                widgetError = null
                scope.launch {
                    graph.prefs.setWidgetId(id)
                    // A new widget starts at its own height, not the last widget's.
                    graph.prefs.setFeedWidgetHeight(0)
                }
            }

            WidgetTarget.Home -> scope.launch {
                val (cols, rows) = spanFor(info)
                val placed = graph.prefs.placeHomeWidget(id, currentPage, cols, rows)
                if (!placed) {
                    runCatching { widgetHost.deleteAppWidgetId(id) }
                    toast("No room left on the desktop for that widget.")
                }
            }
        }
    }

    // A bound widget waiting for its own setup screen to finish before it is placed.
    var configuringWidget by remember {
        mutableStateOf<Triple<WidgetTarget, Int, AppWidgetProviderInfo>?>(null)
    }
    LaunchedEffect(graph) {
        graph.widgetConfigResults.collect { done ->
            val (target, id, info) = configuringWidget ?: return@collect
            configuringWidget = null
            if (done) {
                applyWidget(target, id, info)
            } else {
                // Backed out of setup: the widget would show nothing useful, so it is not placed.
                runCatching { widgetHost.deleteAppWidgetId(id) }
            }
        }
    }

    /**
     * Places a widget that has just been bound, first opening its own setup screen if it has one
     * (a weather widget's place, a notes widget's note), the way Launcher3 does. Widgets that say
     * their setup is optional go straight in.
     */
    fun finishBinding(target: WidgetTarget, id: Int, info: AppWidgetProviderInfo) {
        val optional = info.widgetFeatures and
            AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        val host = activity
        if (info.configure == null || optional || host == null) {
            applyWidget(target, id, info)
            return
        }
        configuringWidget = Triple(target, id, info)
        val started = runCatching {
            widgetHost.startAppWidgetConfigureActivityForResult(
                host,
                id,
                0,
                Graph.REQUEST_CONFIGURE_WIDGET,
                null,
            )
        }.isSuccess
        if (!started) {
            // The setup screen could not be opened; place the widget as it is rather than lose it.
            configuringWidget = null
            applyWidget(target, id, info)
        }
    }

    /** The trash can's drop: removes a home tile and releases a widget's host id. */
    fun removeHomeItem(id: String) {
        val item = homeItems.firstOrNull { it.id == id } ?: return
        if (homeLocked) {
            toast("Home is locked.")
            return
        }
        if (item.kind == HomeItemKind.WIDGET) {
            runCatching { widgetHost.deleteAppWidgetId(item.appWidgetId) }
        }
        scope.launch {
            graph.prefs.updateHome { list -> list.filterNot { entry -> entry.id == id } }
        }
    }

    var pendingWidget by remember { mutableStateOf<Pair<Int, AppWidgetProviderInfo>?>(null) }
    var pendingTarget by remember { mutableStateOf<WidgetTarget?>(null) }
    val widgetPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val pending = pendingWidget
        val target = pendingTarget ?: WidgetTarget.Feed
        pendingWidget = null
        pendingTarget = null
        widgetPickerTarget = null
        if (pending != null) {
            val (id, info) = pending
            val bound = runCatching {
                appWidgetManager.bindAppWidgetIdIfAllowed(id, info.provider)
            }.getOrDefault(false)
            if (bound) {
                finishBinding(target, id, info)
            } else {
                runCatching { widgetHost.deleteAppWidgetId(id) }
                val message = if (result.resultCode == Activity.RESULT_OK) {
                    "That widget could not be bound to Vela."
                } else {
                    "Widget access was declined."
                }
                if (target == WidgetTarget.Feed) widgetError = message else toast(message)
            }
        }
    }

    fun bindWidget(info: AppWidgetProviderInfo, target: WidgetTarget) {
        widgetError = null
        val id = widgetHost.allocateAppWidgetId()
        val allowed = runCatching {
            appWidgetManager.bindAppWidgetIdIfAllowed(id, info.provider)
        }.getOrDefault(false)

        if (allowed) {
            widgetPickerTarget = null
            finishBinding(target, id, info)
            return
        }

        // The framework needs the user to confirm BIND_APPWIDGET for this host and provider.
        pendingWidget = id to info
        pendingTarget = target
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
        }
        val opened = runCatching { widgetPermission.launch(intent) }.isSuccess
        if (!opened) {
            pendingWidget = null
            pendingTarget = null
            toast("This device has no widget permission screen, so widgets cannot be hosted.")
            runCatching { widgetHost.deleteAppWidgetId(id) }
        } else {
            widgetPickerTarget = null
        }
    }

    fun clearFeedWidget() {
        val current = widgetId
        if (current != AppWidgetManager.INVALID_APPWIDGET_ID) {
            runCatching { widgetHost.deleteAppWidgetId(current) }
            widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
            scope.launch { graph.prefs.setWidgetId(AppWidgetManager.INVALID_APPWIDGET_ID) }
        }
    }

    // ---- permissions ------------------------------------------------------------------------
    val calendarPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCalendar = granted
        if (granted) {
            scope.launch { agenda = graph.agenda.load() }
        }
    }

    // ---- panels -----------------------------------------------------------------------------
    fun openFeed() {
        if (!feedEnabled) return
        feedOpen = true
        scope.launch {
            feedAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.9f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    fun closeFeed() {
        feedOpen = false
        scope.launch { feedAnim.animateTo(0f, tween(240)) }
    }

    /**
     * Ends a swipe on the open feed: keeps the panel where the finger left it, then finishes the
     * slide open or shut from there so the page never jumps.
     */
    fun finishFeedSlide(open: Boolean) {
        val from = (feedDrag.value ?: feedAnim.value).coerceIn(0f, 1f)
        scope.launch {
            feedAnim.snapTo(from)
            feedDrag.value = null
            feedOpen = open
            feedAnim.animateTo(
                targetValue = if (open) 1f else 0f,
                animationSpec = if (open) {
                    spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
                } else {
                    tween(240)
                },
            )
        }
    }

    /** Ends a drag: snap the panel to where the finger left it, then finish open or shut. */
    fun settleFeed(progress: Float) {
        scope.launch {
            val clamped = progress.coerceIn(0f, 1f)
            feedAnim.snapTo(clamped)
            feedDrag.value = null
            val open = clamped > 0.2f
            feedOpen = open
            feedAnim.animateTo(
                targetValue = if (open) 1f else 0f,
                animationSpec = if (open) {
                    spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
                } else {
                    tween(240)
                },
            )
        }
    }

    fun openDrawer() {
        closeFeed()
        drawer.open()
    }

    fun closeDrawer() {
        drawer.close()
    }

    fun closeEverything() {
        when {
            readerArticle != null -> readerArticle = null
            overlay != Overlay.NONE -> {
                overlay = Overlay.NONE
                overlayReturnsToSettings = false
            }
            renamingApp != null -> renamingApp = null
            folderTargetId != null -> folderTargetId = null
            dockFolderId != null -> dockFolderId = null
            itemMenuId != null -> itemMenuId = null
            homeMenuOpen -> homeMenuOpen = false
            drawerDrag != null -> drawerDrag = null
            appSheetTarget != null -> appSheetTarget = null
            dockSheetTarget != null -> dockSheetTarget = null
            widgetPickerTarget != null -> widgetPickerTarget = null
            drawer.isOpen -> closeDrawer()
            feedOpen -> closeFeed()
        }
    }

    LaunchedEffect(feedOpen) {
        if (feedOpen) {
            graph.feedStore.refresh(sources, keepDays = feedKeepDays, keep = starredArticles)
            hasCalendar = graph.agenda.hasCalendarPermission()
            agenda = graph.agenda.load()
        }
    }

    LaunchedEffect(graph) {
        graph.homePresses.collect { closeEverything() }
    }

    BackHandler(
        enabled = overlay != Overlay.NONE || folderTargetId != null || dockFolderId != null ||
            itemMenuId != null ||
            homeMenuOpen || appSheetTarget != null || renamingApp != null ||
            widgetPickerTarget != null || drawer.isOpen || feedOpen || readerArticle != null,
    ) {
        if (readerArticle != null) readerArticle = null else closeEverything()
    }

    fun launch(entry: AppEntry) {
        closeDrawer()
        appSheetTarget = null
        closeFeed()
        launchApp(context, entry)
    }

    fun lockDesktop() {
        // The screen going off pauses the activity, which ends any temporary unlock.
        if (!VelaAccessibilityService.lockScreen()) {
            toast("Turn on Vela gestures in Accessibility settings to lock from here.")
        }
    }

    // ---- layout -----------------------------------------------------------------------------
    val feedFraction = feedDrag.value ?: feedAnim.value
    val sheetsOpen = appSheetTarget != null || dockSheetTarget != null || widgetPickerTarget != null ||
        folderTargetId != null || dockFolderId != null || itemMenuId != null || homeMenuOpen ||
        renamingApp != null

    Box(
        Modifier
            .fillMaxSize()
            .homeGestures(
                enabled = !drawer.isOpen && !feedOpen && overlay == Overlay.NONE && !sheetsOpen,
                feedAllowed = currentPage == 0,
                onPageBack = { currentPage = (currentPage - 1).coerceAtLeast(0) },
                onPageForward = { currentPage = (currentPage + 1).coerceAtMost(pageCount - 1) },
                onFeedProgress = { progress -> if (feedEnabled) feedDrag.value = progress },
                onFeedSettle = { progress -> settleFeed(if (feedEnabled) progress else 0f) },
                dockTop = if (dockBounds.height > 0f) dockBounds.top else null,
                onDrawerDrag = { dropPx, heightPx -> drawer.drag(dropPx, heightPx) },
                onDrawerSettle = { drawer.endDrag(0f) },
                onSwipeDown = {
                    if (swipeDownNotifications && !VelaAccessibilityService.openNotifications()) {
                        toast("Turn on Vela gestures in Accessibility settings for notifications.")
                    }
                },
            ),
    ) {
        HomeSurface(
            dockSlots = dockSlots,
            homeItems = homeItems,
            appsByKey = appsByKey,
            grid = grid,
            locked = homeLocked,
            showLabels = showHomeLabels,
            showDots = notificationDots,
            dots = if (notificationDots) notifiedPackages else emptySet(),
            pages = pageCount,
            currentPage = currentPage,
            onPageChange = { currentPage = it },
            onLaunch = { entry -> launch(entry) },
            onLongPressDock = { slot -> dockSheetTarget = slot },
            onReorderDock = { from, to -> scope.launch { graph.prefs.moveDockSlotTo(from, to) } },
            onFoldDock = { dragged, target ->
                scope.launch { graph.prefs.foldDockSlots(dragged, target) }
            },
            onOpenDockFolder = { slot -> dockFolderId = slot.id },
            onMoveDockToHome = { slotId, col, row ->
                scope.launch {
                    when (graph.prefs.moveDockSlotToHome(slotId, currentPage, col, row)) {
                        DropResult.Landed -> Unit
                        DropResult.Unsupported, DropResult.NoRoom, DropResult.AlreadyInDock ->
                            toast("That spot has no room for it.")
                    }
                }
            },
            onFoldHomeIntoDock = { itemId, slotId ->
                scope.launch {
                    when (graph.prefs.foldHomeItemIntoDockSlot(itemId, slotId)) {
                        DropResult.Landed -> Unit
                        DropResult.Unsupported -> toast("A widget can't go in the dock.")
                        DropResult.AlreadyInDock -> toast("That app is already in the dock.")
                        DropResult.NoRoom -> toast("That folder is full (12 apps).")
                    }
                }
            },
            onMoveHomeToDock = { itemId, index ->
                scope.launch {
                    when (graph.prefs.moveHomeItemToDock(itemId, index)) {
                        DropResult.Landed -> Unit
                        DropResult.Unsupported -> toast("A widget can't go in the dock.")
                        DropResult.AlreadyInDock -> toast("That app is already in the dock.")
                        DropResult.NoRoom -> toast("The dock is full (${grid.dock} icons).")
                    }
                }
            },
            onDockBounds = { dockBounds = it },
            externalDragPoint = drawerDrag?.position,
            onExternalDropCell = { externalDropCell = it },
            onOpenDrawer = { openDrawer() },
            onOpenFolder = { item -> folderTargetId = item.id },
            onDropItem = { id, col, row, page ->
                if (homeLocked) {
                    toast("Home is locked.")
                } else {
                    scope.launch {
                        graph.prefs.updateHome { list ->
                            resolveHomeDrop(list, id, col, row, grid.columns, grid.rows, page)
                        }
                    }
                }
            },
            onLongPressItem = { item -> itemMenuId = item.id },
            onLongPressEmpty = { homeMenuOpen = true },
            onDoubleTapEmpty = {
                if (doubleTapLock) lockDesktop()
            },
            onRemoveItem = { id -> removeHomeItem(id) },
            widget = { item ->
                HomeWidgetView(
                    host = widgetHost,
                    manager = appWidgetManager,
                    widgetId = item.appWidgetId,
                )
            },
        )

        FeedPanel(
            fraction = feedFraction,
            agenda = agenda,
            hasCalendar = hasCalendar,
            feedState = feedState,
            sources = sources,
            starred = starredArticles,
            read = readArticles,
            largeImages = feedLargeImages,
            widgetFirst = feedWidgetFirst,
            widgetSlot = {
                WidgetSlot(
                    host = widgetHost,
                    manager = appWidgetManager,
                    widgetId = widgetId,
                    error = widgetError,
                    heightDp = feedWidgetHeight,
                    onHeightChange = { height ->
                        scope.launch { graph.prefs.setFeedWidgetHeight(height) }
                    },
                    onPick = { widgetPickerTarget = WidgetTarget.Feed },
                    onClear = { clearFeedWidget() },
                )
            },
            onRefresh = {
                scope.launch {
                    graph.feedStore.refresh(
                        sources,
                        force = true,
                        keepDays = feedKeepDays,
                        keep = starredArticles,
                    )
                    agenda = graph.agenda.load()
                }
            },
            onGrantCalendar = { calendarPermission.launch(Manifest.permission.READ_CALENDAR) },
            onManageSources = {
                overlayReturnsToSettings = false
                overlay = Overlay.SOURCES
            },
            onOpenLink = { link -> openExternal(context, link) },
            onOpenArticle = { item -> readerArticle = item },
            onSetStar = { id, star ->
                scope.launch { graph.prefs.setArticleStarred(id, star) }
            },
            onSetRead = { id, isRead ->
                scope.launch { graph.prefs.setArticleRead(id, isRead) }
            },
            // Swiping left on the feed slides it back out, the way it was pulled in.
            modifier = Modifier.feedSlideToClose(
                enabled = feedOpen,
                onProgress = { progress -> feedDrag.value = progress },
                onSettle = { close -> finishFeedSlide(open = !close) },
            ),
        )

        readerArticle?.let { article ->
            ArticleReaderScreen(
                item = article,
                textScale = FEED_TEXT_SCALES.getOrElse(feedTextSize) { 1f },
                starred = article.id in starredArticles,
                read = article.id in readArticles,
                onClose = { readerArticle = null },
                onOpenOriginal = { article.link?.let { link -> openExternal(context, link) } },
                onSetStar = { star ->
                    scope.launch { graph.prefs.setArticleStarred(article.id, star) }
                },
                onSetRead = { isRead ->
                    scope.launch { graph.prefs.setArticleRead(article.id, isRead) }
                },
                onShare = {
                    article.link?.let { link ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, article.title)
                            putExtra(Intent.EXTRA_TEXT, link)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(intent, "Share article"))
                        }
                    }
                },
            )
        }

        if (showHomePrompt) {
            AlertDialog(
                onDismissRequest = {
                    showHomePrompt = false
                    scope.launch { graph.prefs.setHomePromptSeen(true) }
                },
                title = { Text("Make Vela your home app") },
                text = {
                    Text(
                        "Vela only appears when you press Home once Android treats it as the " +
                            "home app. You can change this later in system settings.",
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showHomePrompt = false
                            scope.launch { graph.prefs.setHomePromptSeen(true) }
                            requestDefaultHome(context, activity)
                        },
                    ) { Text("Set as home") }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            showHomePrompt = false
                            scope.launch { graph.prefs.setHomePromptSeen(true) }
                        },
                    ) { Text("Not now") }
                },
            )
        }

        // Drawn while there is anything of it on screen. Its position is the only state involved,
        // so the drawer cannot be left composed by a gesture that never finished.
        if (drawer.fraction > 0.002f) {
            Box(
                // Fading the drawer keeps its tiles in place, so the drag that started on one keeps
                // reporting pointer positions that still line up with the desktop behind it. The
                // slide itself follows the finger, as the feed's does.
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = size.height * (1f - drawer.fraction)
                        alpha = 1f - drawerSlide
                    },
            ) {
                AppDrawer(
                    apps = displayApps,
                    tabs = tabs,
                    activeTabId = activeTabId,
                    drawerColumns = grid.drawerColumns,
                    hiddenKeys = hiddenKeys,
                    onSelectTab = { id -> scope.launch { graph.prefs.setActiveTabId(id) } },
                    onAddTab = { name ->
                        scope.launch {
                            val id = graph.prefs.addTab(name)
                            graph.prefs.setActiveTabId(id)
                        }
                    },
                    onOpenSettings = {
                        overlayReturnsToSettings = false
                        overlay = Overlay.SETTINGS
                    },
                    onLaunch = { entry -> launch(entry) },
                    onLongPressApp = { app -> appSheetTarget = app },
                    onDragStart = { app, position ->
                        if (!homeLocked) drawerDrag = DrawerDrag(app, position)
                    },
                    onDragMove = { position ->
                        drawerDrag = drawerDrag?.copy(position = position)
                    },
                    onDragEnd = { app ->
                        val cell = externalDropCell
                        val page = currentPage
                        drawerDrag = null
                        if (homeLocked) {
                            toast("Home is locked.")
                        } else if (cell != null) {
                            scope.launch {
                                if (graph.prefs.addHomeAppAt(app.key, page, cell.first, cell.second)) {
                                    closeDrawer()
                                } else {
                                    toast("That space can't take another app.")
                                }
                            }
                        }
                    },
                    onDragCancel = { drawerDrag = null },
                    // Pulling the drawer down carries it with the finger, one pixel of finger for
                    // one pixel of drawer, and letting go settles it from wherever it was left.
                    // A drawer that is only part way out is pulled too: the slide takes the drag
                    // from the fraction it already has, so catching a close cannot restart it.
                    onPullDrag = { dropPx, heightPx -> drawer.drag(dropPx, heightPx) },
                    onPullEnd = { velocity -> drawer.endDrag(velocity) },
                    onClose = { closeDrawer() },
                )
            }
        }

        drawerDrag?.let { drag ->
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (drag.position.x - ghostHalfPx).roundToInt(),
                            (drag.position.y - ghostHalfPx).roundToInt(),
                        )
                    }
                    .size(56.dp)
                    .zIndex(20f),
            ) {
                AppIcon(drag.app, Modifier.fillMaxSize())
            }
        }

        AnimatedVisibility(
            visible = overlay == Overlay.TABS,
            enter = fadeIn(tween(160)) + slideInHorizontally { it / 4 },
            exit = fadeOut(tween(120)) + slideOutHorizontally { it / 4 },
        ) {
            TabEditorScreen(
                tabs = tabs,
                apps = displayApps,
                onBack = {
                    val backTo = if (overlayReturnsToSettings) Overlay.SETTINGS else Overlay.NONE
                    overlayReturnsToSettings = false
                    overlay = backTo
                },
                onCreate = { name -> scope.launch { graph.prefs.addTab(name) } },
                onRename = { tab, name -> scope.launch { graph.prefs.renameTab(tab.id, name) } },
                onDelete = { tab ->
                    scope.launch {
                        graph.prefs.deleteTab(tab.id)
                        if (activeTabId == tab.id) graph.prefs.setActiveTabId(null)
                    }
                },
                onToggleApp = { tabId, appKey ->
                    scope.launch { graph.prefs.toggleApp(tabId, appKey) }
                },
            )
        }

        AnimatedVisibility(
            visible = overlay == Overlay.SOURCES,
            enter = fadeIn(tween(160)) + slideInHorizontally { it / 4 },
            exit = fadeOut(tween(120)) + slideOutHorizontally { it / 4 },
        ) {
            FeedSourcesScreen(
                feeds = sources,
                onBack = {
                    val backTo = if (overlayReturnsToSettings) Overlay.SETTINGS else Overlay.NONE
                    overlayReturnsToSettings = false
                    overlay = backTo
                },
                onAdd = { name, url, folder ->
                    scope.launch {
                        // The address may be a site rather than a feed; find what it advertises.
                        val resolved = FeedDiscovery.resolve(url)
                        graph.prefs.addFeed(name, resolved, folder)
                        if (resolved != url) toast("Found the feed at ${hostOf(resolved)}")
                    }
                },
                onRemove = { feed -> scope.launch { graph.prefs.removeFeed(feed.id) } },
                onSetFolder = { feed, folder ->
                    scope.launch { graph.prefs.setFeedFolder(feed.id, folder) }
                },
                onRestoreDefaults = {
                    scope.launch {
                        val merged = (sources + app.vela.launcher.data.DefaultFeeds.sources)
                            .distinctBy { it.url }
                        graph.prefs.setFeeds(merged)
                    }
                },
                onImportOpml = { uri ->
                    scope.launch {
                        val text = TextFiles.read(context, uri).getOrNull()
                        val imported = text?.let(Opml::read).orEmpty()
                        if (imported.isEmpty()) {
                            toast("That file does not list any feeds.")
                        } else {
                            val merged = (sources + imported).distinctBy { it.url }
                            graph.prefs.setFeeds(merged)
                            toast(
                                if (imported.size == 1) {
                                    "Imported 1 feed."
                                } else {
                                    "Imported ${imported.size} feeds."
                                },
                            )
                        }
                    }
                },
                onExportOpml = { uri ->
                    scope.launch {
                        val saved = TextFiles.write(context, uri, Opml.write(sources))
                        toast(
                            if (saved.isSuccess) {
                                "Exported ${sources.size} feeds."
                            } else {
                                "Could not export the feeds."
                            },
                        )
                    }
                },
            )
        }

        AnimatedVisibility(
            visible = overlay == Overlay.SETTINGS,
            enter = fadeIn(tween(160)) + slideInHorizontally { it / 4 },
            exit = fadeOut(tween(120)) + slideOutHorizontally { it / 4 },
        ) {
            SettingsScreen(
                grid = grid,
                onGridChange = { next -> scope.launch { graph.prefs.setGrid(next) } },
                doubleTapLock = doubleTapLock,
                onDoubleTapLock = { enabled ->
                    scope.launch { graph.prefs.setDoubleTapLock(enabled) }
                },
                swipeDownNotifications = swipeDownNotifications,
                onSwipeDownNotifications = { enabled ->
                    scope.launch { graph.prefs.setSwipeDownNotifications(enabled) }
                },
                rotateHome = rotateHome,
                onRotateHome = { enabled -> scope.launch { graph.prefs.setRotateHome(enabled) } },
                showHomeLabels = showHomeLabels,
                onShowHomeLabels = { enabled ->
                    scope.launch { graph.prefs.setShowHomeLabels(enabled) }
                },
                notificationDots = notificationDots,
                onNotificationDots = { enabled ->
                    scope.launch { graph.prefs.setNotificationDots(enabled) }
                },
                notificationAccess = notificationAccess,
                onOpenNotificationAccess = { VelaNotificationListener.requestAccess(context) },
                homeLocked = homeLockEnabled,
                onHomeLockChange = { locked ->
                    unlockedForNow = false
                    homeLockEnabled = locked
                    scope.launch { graph.prefs.setHomeLock(locked) }
                },
                accessibilityEnabled = accessibilityEnabled,
                onOpenAccessibility = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                },
                tabCount = tabs.size,
                onEditTabs = {
                    overlayReturnsToSettings = true
                    overlay = Overlay.TABS
                },
                feedCount = sources.size,
                feedEnabled = feedEnabled,
                onFeedEnabled = { enabled ->
                    scope.launch { graph.prefs.setFeedEnabled(enabled) }
                },
                feedLargeImages = feedLargeImages,
                onFeedLargeImages = { large ->
                    scope.launch { graph.prefs.setFeedLargeImages(large) }
                },
                feedTextSize = feedTextSize,
                onFeedTextSize = { step -> scope.launch { graph.prefs.setFeedTextSize(step) } },
                feedRefreshMinutes = feedRefreshMinutes,
                onFeedRefreshMinutes = { minutes ->
                    scope.launch { graph.prefs.setFeedRefreshMinutes(minutes) }
                },
                feedWifiOnly = feedWifiOnly,
                onFeedWifiOnly = { wifi -> scope.launch { graph.prefs.setFeedWifiOnly(wifi) } },
                feedWidgetFirst = feedWidgetFirst,
                onFeedWidgetFirst = { first ->
                    scope.launch { graph.prefs.setFeedWidgetFirst(first) }
                },
                feedKeepDays = feedKeepDays,
                onFeedKeepDays = { days -> scope.launch { graph.prefs.setFeedKeepDays(days) } },
                onManageFeeds = {
                    overlayReturnsToSettings = true
                    overlay = Overlay.SOURCES
                },
                onExportBackup = { uri ->
                    scope.launch {
                        val saved = BackupArchive.write(context, uri, graph.prefs.exportSnapshot())
                        toast(
                            if (saved.isSuccess) "Backup saved." else "Could not save the backup.",
                        )
                    }
                },
                onImportBackup = { uri ->
                    scope.launch {
                        val restored = BackupArchive.read(context, uri).getOrNull()
                            ?.let { raw ->
                                graph.prefs.importSnapshot(raw, apps.map { it.key }.toSet())
                            } == true
                        toast(
                            if (restored) {
                                "Backup restored."
                            } else {
                                "That file isn't a Vela backup."
                            },
                        )
                    }
                },
                onBack = { overlay = Overlay.NONE },
            )
        }

        folderTargetId?.let { id ->
            homeItems.firstOrNull { it.id == id }?.folder?.let { model ->
                FolderSheet(
                    folderId = id,
                    folder = model,
                    appsByKey = appsByKey,
                    onLaunch = { app -> launch(app) },
                    onSetSmart = { smart ->
                        // Loom closes the folder when cover mode changes, so the new look is visible.
                        folderTargetId = null
                        scope.launch {
                            graph.prefs.updateHome { list ->
                                list.map { item ->
                                    if (item.id == id) {
                                        item.copy(folder = item.folder?.copy(smart = smart))
                                    } else {
                                        item
                                    }
                                }
                            }
                        }
                    },
                    onRename = { name ->
                        scope.launch {
                            graph.prefs.updateHome { list ->
                                list.map { item ->
                                    if (item.id == id) {
                                        item.copy(folder = item.folder?.copy(name = name))
                                    } else {
                                        item
                                    }
                                }
                            }
                        }
                    },
                    onRemoveApp = { key ->
                        if (homeLocked) {
                            toast("Home is locked.")
                        } else {
                            // The last app takes the folder with it, so the sheet goes too.
                            if (model.appKeys.size <= 1) folderTargetId = null
                            scope.launch {
                                graph.prefs.updateHome { list ->
                                    removeFolderApp(list, id, key)
                                }
                            }
                        }
                    },
                    onDeleteFolder = {
                        if (homeLocked) {
                            toast("Home is locked.")
                        } else {
                            folderTargetId = null
                            scope.launch {
                                graph.prefs.updateHome { list ->
                                    list.filterNot { it.id == id }
                                }
                            }
                        }
                    },
                    onDismiss = { folderTargetId = null },
                )
            }
        }

        dockFolderId?.let { id ->
            dockSlots.firstOrNull { it.id == id }?.folder?.let { model ->
                val dockIndex = dockSlots.indexOfFirst { it.id == id }
                FolderSheet(
                    folderId = id,
                    folder = model,
                    appsByKey = appsByKey,
                    onLaunch = { app -> launch(app) },
                    onSetSmart = { smart ->
                        // Loom closes the folder when cover mode changes, so the new look is visible.
                        dockFolderId = null
                        scope.launch {
                            graph.prefs.updateDockFolder(id) { folder -> folder.copy(smart = smart) }
                        }
                    },
                    onRename = { name ->
                        scope.launch {
                            graph.prefs.updateDockFolder(id) { folder -> folder.copy(name = name) }
                        }
                    },
                    onRemoveApp = { key ->
                        // The last app takes the folder with it, so the sheet closes with it.
                        if (model.appKeys.size <= 1) dockFolderId = null
                        scope.launch { graph.prefs.removeFromDock(key) }
                    },
                    onDeleteFolder = {
                        dockFolderId = null
                        scope.launch { graph.prefs.removeDockFolder(id) }
                    },
                    onMoveLeft = if (dockIndex > 0) {
                        {
                            dockFolderId = null
                            scope.launch { graph.prefs.moveDockSlot(id, -1) }
                        }
                    } else {
                        null
                    },
                    onMoveRight = if (dockIndex >= 0 && dockIndex < dockSlots.size - 1) {
                        {
                            dockFolderId = null
                            scope.launch { graph.prefs.moveDockSlot(id, 1) }
                        }
                    } else {
                        null
                    },
                    onDismiss = { dockFolderId = null },
                )
            }
        }

        itemMenuId?.let { id -> homeItems.firstOrNull { it.id == id } }?.let { item ->
            val app = item.appKey?.let { appsByKey[it] }
            HomeItemSheet(
                item = item,
                app = app,
                onOpen = {
                    itemMenuId = null
                    when (item.kind) {
                        HomeItemKind.APP -> app?.let { launch(it) }
                        HomeItemKind.FOLDER -> folderTargetId = item.id
                        HomeItemKind.WIDGET -> Unit
                    }
                },
                onOpenFolder = {
                    itemMenuId = null
                    folderTargetId = item.id
                },
                onSetSmart = { smart ->
                    itemMenuId = null
                    scope.launch {
                        graph.prefs.updateHome { list ->
                            list.map { entry ->
                                if (entry.id == item.id) {
                                    entry.copy(folder = entry.folder?.copy(smart = smart))
                                } else {
                                    entry
                                }
                            }
                        }
                    }
                },
                onAppInfo = {
                    itemMenuId = null
                    app?.let { openAppInfo(context, it) }
                },
                onRemove = {
                    itemMenuId = null
                    if (homeLocked) {
                        toast("Home is locked.")
                    } else {
                        if (item.kind == HomeItemKind.WIDGET) {
                            runCatching { widgetHost.deleteAppWidgetId(item.appWidgetId) }
                        }
                        scope.launch {
                            graph.prefs.updateHome { list -> list.filterNot { it.id == item.id } }
                        }
                    }
                },
                shortcuts = tileShortcuts,
                onShortcut = { shortcut ->
                    itemMenuId = null
                    launchShortcut(context, shortcut)
                },
                pageCount = pageCount,
                onMoveToPage = { destination ->
                    itemMenuId = null
                    scope.launch {
                        graph.prefs.updateHome { list ->
                            val moving = list.firstOrNull { it.id == item.id }
                                ?: return@updateHome list
                            val others = list.filterNot { it.id == item.id }
                            val spot = firstFreeCell(
                                others,
                                moving.spanCols,
                                moving.spanRows,
                                grid.columns,
                                grid.rows,
                                destination,
                            )
                            if (spot == null) {
                                list
                            } else {
                                list.map { entry ->
                                    if (entry.id == item.id) {
                                        entry.copy(
                                            page = destination,
                                            col = spot.first,
                                            row = spot.second,
                                        )
                                    } else {
                                        entry
                                    }
                                }
                            }
                        }
                    }
                },
                onDismiss = { itemMenuId = null },
            )
        }

        if (homeMenuOpen) {
            HomeEmptySheet(
                locked = homeLocked,
                pageCount = pageCount,
                onAddPage = {
                    homeMenuOpen = false
                    if (homeLocked) {
                        toast("Home is locked.")
                    } else {
                        homePages = pageCount + 1
                        currentPage = pageCount
                        scope.launch { graph.prefs.setHomePages(pageCount + 1) }
                    }
                },
                onAddWidget = {
                    homeMenuOpen = false
                    if (homeLocked) {
                        toast("Home is locked.")
                    } else {
                        widgetPickerTarget = WidgetTarget.Home
                    }
                },
                onWallpaper = {
                    homeMenuOpen = false
                    if (!openWallpaperPicker(context)) {
                        toast("No wallpaper picker on this device.")
                    }
                },
                onOpenDrawer = {
                    homeMenuOpen = false
                    openDrawer()
                },
                onOpenSettings = {
                    homeMenuOpen = false
                    overlayReturnsToSettings = false
                    overlay = Overlay.SETTINGS
                },
                onLockChange = { locked ->
                    if (!locked) {
                        // Unlocking here is for this visit only; the setting stays on.
                        unlockedForNow = true
                    } else {
                        unlockedForNow = false
                        if (!homeLockEnabled) {
                            homeLockEnabled = true
                            scope.launch { graph.prefs.setHomeLock(true) }
                        }
                    }
                },
                onDismiss = { homeMenuOpen = false },
            )
        }

        widgetPickerTarget?.let { target ->
            WidgetPickerScreen(
                manager = appWidgetManager,
                hasWidget = target == WidgetTarget.Feed &&
                    widgetId != AppWidgetManager.INVALID_APPWIDGET_ID,
                revision = packagesRevision,
                subtitle = if (target == WidgetTarget.Feed) {
                    "It will sit at the top of the feed, above what's next."
                } else {
                    "It will take the first free space on the desktop that fits its size."
                },
                onSelect = { info -> bindWidget(info, target) },
                onRemove = {
                    if (target == WidgetTarget.Feed) {
                        clearFeedWidget()
                        widgetPickerTarget = null
                    }
                },
                onDismiss = { widgetPickerTarget = null },
            )
        }

        appSheetTarget?.let { target ->
            val alreadyOnHome = homeItems.any { item ->
                item.appKey == target.key || item.folder?.appKeys?.contains(target.key) == true
            }
            AppActionSheet(
                entry = target,
                tabs = tabs,
                isOnHome = alreadyOnHome,
                isHidden = target.key in hiddenKeys,
                shortcuts = drawerShortcuts,
                onShortcut = { shortcut ->
                    appSheetTarget = null
                    launchShortcut(context, shortcut)
                },
                onToggleTab = { tabId -> scope.launch { graph.prefs.toggleApp(tabId, target.key) } },
                onAddToHome = {
                    appSheetTarget = null
                    if (homeLocked) {
                        toast("Home is locked.")
                    } else {
                        scope.launch {
                            var added = graph.prefs.addHomeApp(target.key, currentPage)
                            if (!added) {
                                for (page in currentPage + 1 until pageCount) {
                                    if (graph.prefs.addHomeApp(target.key, page)) {
                                        added = true
                                        currentPage = page
                                        break
                                    }
                                }
                            }
                            if (!added) {
                                val next = pageCount
                                homePages = next + 1
                                graph.prefs.setHomePages(next + 1)
                                added = graph.prefs.addHomeApp(target.key, next)
                                if (added) currentPage = next
                            }
                            if (!added) toast("The desktop grid is full.")
                        }
                    }
                },
                onRename = {
                    appSheetTarget = null
                    renamingApp = target
                },
                onToggleHidden = {
                    val hide = target.key !in hiddenKeys
                    appSheetTarget = null
                    scope.launch { graph.prefs.setHidden(target.key, hide) }
                },
                isOnDock = target.key in dockAppKeys(dockSlots),
                onToggleDock = {
                    appSheetTarget = null
                    scope.launch {
                        if (target.key in dockAppKeys(dockSlots)) {
                            graph.prefs.removeFromDock(target.key)
                        } else if (!graph.prefs.addToDock(target.key)) {
                            toast("The dock is full (${grid.dock} icons).")
                        }
                    }
                },
                onOpen = { launch(target) },
                onAppInfo = {
                    openAppInfo(context, target)
                    appSheetTarget = null
                },
                onDismiss = { appSheetTarget = null },
            )
        }

        dockSheetTarget?.let { slot ->
            val dockIndex = dockSlots.indexOfFirst { it.id == slot.id }
            val folder = slot.folder
            val folderApps = folder?.appKeys.orEmpty().mapNotNull(appsByKey::get)
            val app = slot.appKey?.let(appsByKey::get)
            val appForInfo = app
            DockItemSheet(
                title = folder?.name ?: app?.label ?: "Shortcut",
                subtitle = when {
                    folder == null -> "In the dock"
                    folderApps.size == 1 -> "1 app · In the dock"
                    else -> "${folderApps.size} apps · In the dock"
                },
                canMoveLeft = dockIndex > 0,
                canMoveRight = dockIndex >= 0 && dockIndex < dockSlots.size - 1,
                onMoveLeft = {
                    dockSheetTarget = null
                    scope.launch { graph.prefs.moveDockSlot(slot.id, -1) }
                },
                onMoveRight = {
                    dockSheetTarget = null
                    scope.launch { graph.prefs.moveDockSlot(slot.id, 1) }
                },
                onOpenContents = if (folder != null) {
                    {
                        dockSheetTarget = null
                        dockFolderId = slot.id
                    }
                } else {
                    null
                },
                onAppInfo = if (appForInfo != null) {
                    {
                        dockSheetTarget = null
                        openAppInfo(context, appForInfo)
                    }
                } else {
                    null
                },
                onRemove = {
                    dockSheetTarget = null
                    scope.launch {
                        if (folder != null) {
                            graph.prefs.removeDockFolder(slot.id)
                        } else {
                            slot.appKey?.let { key -> graph.prefs.removeFromDock(key) }
                        }
                    }
                },
                removeLabel = if (folder != null) "Remove folder from dock" else "Remove from dock",
                onDismiss = { dockSheetTarget = null },
            )
        }

        renamingApp?.let { entry ->
            RenameAppDialog(
                entry = entry,
                customName = labels[entry.key],
                onSave = { name ->
                    renamingApp = null
                    scope.launch { graph.prefs.setLabel(entry.key, name) }
                },
                onDismiss = { renamingApp = null },
            )
        }
    }
}

@Composable
private fun AppActionSheet(
    entry: AppEntry,
    tabs: List<DrawerTab>,
    isOnHome: Boolean,
    isHidden: Boolean,
    isOnDock: Boolean,
    shortcuts: List<AppShortcut>,
    onShortcut: (AppShortcut) -> Unit,
    onToggleTab: (String) -> Unit,
    onAddToHome: () -> Unit,
    onToggleDock: () -> Unit,
    onRename: () -> Unit,
    onToggleHidden: () -> Unit,
    onOpen: () -> Unit,
    onAppInfo: () -> Unit,
    onDismiss: () -> Unit,
) {
    BottomSheet(title = entry.label, subtitle = entry.packageName, onDismiss = onDismiss) {
        SheetAction(Icons.Rounded.PlayArrow, "Open", onOpen)
        if (shortcuts.isNotEmpty()) {
            Spacer(Modifier.size(10.dp))
            SectionLabel("Shortcuts")
            shortcuts.forEach { shortcut ->
                ShortcutRow(shortcut) { onShortcut(shortcut) }
            }
        }
        if (!isOnHome) {
            SheetAction(Icons.Rounded.Add, "Add to home", onAddToHome)
        }
        SheetAction(
            icon = if (isOnDock) Icons.Rounded.Remove else Icons.Rounded.Add,
            label = if (isOnDock) "Remove from dock" else "Add to dock",
            onClick = onToggleDock,
        )
        SheetAction(Icons.Rounded.Edit, "Rename", onRename)
        SheetAction(
            icon = if (isHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
            label = if (isHidden) "Unhide from drawer" else "Hide from drawer",
            onClick = onToggleHidden,
        )
        SheetAction(Icons.Rounded.Info, "App info", onAppInfo)

        if (tabs.isNotEmpty()) {
            Spacer(Modifier.size(10.dp))
            SectionLabel("In your tabs")
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                tabs.forEach { tab ->
                    val selected = entry.key in tab.appKeys
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onToggleTab(tab.id) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = tab.name,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (selected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Checkbox(checked = selected, onCheckedChange = { onToggleTab(tab.id) })
                    }
                }
            }
            Spacer(Modifier.size(6.dp))
            Text(
                text = "An app in a tab shows only there, not under All apps.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            )
        } else {
            Spacer(Modifier.size(12.dp))
            Text(
                text = "Give your drawer tabs names first, then you can assign apps like this one to them.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
private fun SheetAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}
