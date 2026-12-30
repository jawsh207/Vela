/**
 * The home screen as a whole: the desktop and dock, the feed that slides in from the left, the
 * drawer that slides up, and the pages and menus laid over them.
 *
 * This file only arranges things and passes on what the person did. What is shown and every change
 * to it lives in [LauncherViewModel]; the drawer's slide is [DrawerSlide], and placing widgets is
 * [WidgetBinder]. The state kept here is only which panel or menu is open right now.
 */
package app.vela.launcher.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Rect
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.vela.launcher.R
import app.vela.launcher.VelaAccessibilityService
import app.vela.launcher.VelaNotificationListener
import app.vela.launcher.data.DockSpot
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.AppShortcut
import app.vela.launcher.data.DockSlot
import app.vela.launcher.data.FeedItem
import app.vela.launcher.data.HomeItemKind
import app.vela.launcher.data.ProfileKind
import app.vela.launcher.data.canAddPageFor
import app.vela.launcher.data.dockAppKeys
import app.vela.launcher.ui.theme.VelaTheme
import app.vela.launcher.util.LaunchSource
import app.vela.launcher.util.launchApp
import app.vela.launcher.util.launchShortcut
import app.vela.launcher.util.canUninstall
import app.vela.launcher.util.openAppInfo
import app.vela.launcher.util.uninstallApp
import app.vela.launcher.util.openExternal
import app.vela.launcher.util.shareLink
import app.vela.launcher.util.openWallpaperPicker
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import androidx.compose.foundation.pager.rememberPagerState

/** Which full page is laid over the home screen. */
private enum class Overlay { NONE, TABS, SOURCES, SETTINGS }

/** How the feed slides in and out: critically damped, so it never bounces against the edge. */
private val FeedSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/** How pages settle after a swipe: quick and without a bounce at the edge. */
private val PageSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/** Loom's five reader text sizes. */
private val FEED_TEXT_SCALES = listOf(0.9f, 1f, 1.15f, 1.3f, 1.5f)

/** How long after the apps are there the drawer is built, for the home screen to be drawn first. */
private const val DRAWER_BUILD_DELAY_MILLIS = 800L

/** The longest a long-press menu waits for its app's shortcuts before it opens without them. */
private const val SHORTCUTS_WAIT_MILLIS = 300L

/**
 * Root of the launcher UI: the theme around [LauncherContent]. [onBarIcons] is told whether the
 * status and navigation bar icons should be dark while a panel is behind them, or null when the
 * wallpaper is.
 */
@Composable
fun LauncherScreen(onBarIcons: (dark: Boolean?) -> Unit) {
    VelaTheme {
        LauncherContent(viewModel(), onBarIcons)
    }
}

@Composable
private fun LauncherContent(vm: LauncherViewModel, onBarIcons: (dark: Boolean?) -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    // Widgets keep it, inside a home screen that is laid out from the left; see [FromTheLeft].
    val readingDirection = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()

    val settings by vm.settings.collectAsStateWithLifecycle()
    val layout by vm.layout.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val appsByKey by vm.appsByKey.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val homeLocked by vm.homeLocked.collectAsStateWithLifecycle()
    val feedState by vm.feed.collectAsStateWithLifecycle()
    val marks by vm.marks.collectAsStateWithLifecycle()
    val agenda by vm.agenda.collectAsStateWithLifecycle()
    val hasCalendar by vm.hasCalendar.collectAsStateWithLifecycle()
    val packagesRevision by vm.packagesRevision.collectAsStateWithLifecycle()
    val shortcutIcons by vm.shortcutIcons.collectAsStateWithLifecycle()
    val notifiedPackages by VelaNotificationListener.packages.collectAsStateWithLifecycle()

    // The widget whose resize frame is shown.
    var resizeFor by remember { mutableStateOf<String?>(null) }
    // While something is dragged past the last page there can be one more page than is saved.
    var dragPages by remember { mutableIntStateOf(0) }
    val pageCount = maxOf(layout.pageCount, dragPages)
    // The pages' position: the home gesture moves it with the finger and a spring settles it.
    val pagerState = rememberPagerState(pageCount = { maxOf(layout.pageCount, dragPages) })
    val currentPage = pagerState.currentPage
    // A page asked for that may not exist yet (one just added), shown as soon as it does.
    var pendingPage by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(pendingPage, pageCount) {
        val target = pendingPage ?: return@LaunchedEffect
        if (target < pageCount) {
            pendingPage = null
            // Launched apart from this effect, which ends as soon as the request is cleared.
            scope.launch { pagerState.animateScrollToPage(target, animationSpec = PageSpring) }
        }
    }
    val grid = layout.grid
    val iconSizes = rememberIconSizes(grid)
    // A widget just placed, shown with its resize frame as soon as the saved layout has it.
    var placedWidget by remember { mutableStateOf<String?>(null) }
    val binder = rememberWidgetBinder(vm, currentPage, grid, onPlaced = { placedWidget = it })
    LaunchedEffect(placedWidget, layout.homeItems) {
        val item = layout.homeItems.firstOrNull { it.id == placedWidget } ?: return@LaunchedEffect
        placedWidget = null
        resizeFor = item.id
        if (item.page != pagerState.targetPage) pendingPage = item.page
    }
    LaunchedEffect(layout.pageCount) { if (layout.pageCount >= dragPages) dragPages = 0 }
    // The frame counts only while its widget is on the page shown, so it can never block another.
    val resizing = resizeFor != null &&
        layout.homeItems.any { it.id == resizeFor && it.page == pagerState.currentPage }

    // Which panel, page or menu is open. Nothing else about the home screen is kept here.
    val drawer = remember(scope) { DrawerSlide(scope) }
    // An app carried out of the drawer, and where the finger is: the second is read only while
    // laying out, so the carry never recomposes this screen.
    var drawerDragApp by remember { mutableStateOf<AppEntry?>(null) }
    var drawerDragPos by remember { mutableStateOf(Offset.Zero) }
    // The Remove / Uninstall bar at the top, shared by every kind of drag.
    val dropBar = remember { DropBarState() }
    // A tab to open the tab editor on, when it was opened from that tab's "+" in the drawer.
    var tabsStartId by remember { mutableStateOf<String?>(null) }
    // A widget carried out of the picker, and where the finger is.
    var pickerDrag by remember { mutableStateOf<CarriedWidget?>(null) }
    var pickerDragPos by remember { mutableStateOf(Offset.Zero) }
    val pickerFade by animateFloatAsState(
        targetValue = if (pickerDrag != null) 0f else 1f,
        animationSpec = tween(150),
        label = "pickerFade",
    )
    var externalDropCell by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // The same when it is over the dock instead.
    var externalDockSpot by remember { mutableStateOf<DockSpot?>(null) }
    var dockBounds by remember { mutableStateOf(ComposeRect.Zero) }
    var feedOpen by remember { mutableStateOf(false) }
    val feedAnim = remember { Animatable(0f) }
    val feedDrag = remember { mutableStateOf<Float?>(null) }
    var readerArticle by remember { mutableStateOf<FeedItem?>(null) }
    var overlay by remember { mutableStateOf(Overlay.NONE) }
    var overlayReturnsToSettings by remember { mutableStateOf(false) }
    var appSheetTarget by remember { mutableStateOf<AppEntry?>(null) }
    var dockSheetTarget by remember { mutableStateOf<DockSlot?>(null) }
    var renamingApp by remember { mutableStateOf<AppEntry?>(null) }
    var widgetPickerTarget by remember { mutableStateOf<WidgetTarget?>(null) }
    // However the picker closed (Back, Home), nothing is carried out of it any more.
    LaunchedEffect(widgetPickerTarget) { if (widgetPickerTarget == null) pickerDrag = null }
    var folderTargetId by remember { mutableStateOf<String?>(null) }
    var dockFolderId by remember { mutableStateOf<String?>(null) }
    var itemMenuId by remember { mutableStateOf<String?>(null) }
    var homeMenuOpen by remember { mutableStateOf(false) }
    // An app long-pressed inside an open folder, and the dialogs a menu can open.
    var folderAppMenu by remember { mutableStateOf<AppEntry?>(null) }
    var tabsFor by remember { mutableStateOf<AppEntry?>(null) }
    var movePageFor by remember { mutableStateOf<String?>(null) }
    var renameFolderFor by remember { mutableStateOf<String?>(null) }
    var notificationAccess by remember { mutableStateOf(VelaNotificationListener.isEnabled(context)) }
    var accessibilityEnabled by remember { mutableStateOf(VelaAccessibilityService.isEnabled) }
    // The shortcuts of the app whose menu is open, with that app's key; null until they are loaded.
    var loadedShortcuts by remember { mutableStateOf<Pair<String, List<AppShortcut>>?>(null) }
    // Where the last touch went down, so a launched app grows out of the icon that was touched.
    var lastTouch by remember { mutableStateOf<Offset?>(null) }

    val drawerSlide by animateFloatAsState(
        targetValue = if (drawerDragApp != null) 1f else 0f,
        animationSpec = tween(150),
        label = "drawerSlide",
    )
    val ghostHalfPx = with(density) { iconSizes.drawer.toPx() / 2f }
    val iconPx = with(density) { iconSizes.home.toPx() }.roundToInt()

    // The small buzz a long press gives in every launcher, as a menu opens under the finger.
    val haptics = LocalHapticFeedback.current
    fun buzz() = haptics.performHapticFeedback(HapticFeedbackType.LongPress)

    fun toast(text: UiText) {
        Toast.makeText(context, text.resolve(context), Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(vm) { vm.messages.collect { toast(it) } }

    LaunchedEffect(configuration.screenWidthDp, configuration.screenHeightDp) {
        vm.ensureDefaultGrid(
            configuration.screenWidthDp,
            configuration.screenHeightDp,
            configuration.smallestScreenWidthDp,
        )
    }

    // A long-pressed app's shortcuts, for its menu. The menu waits for them: added to an open menu,
    // they would push its actions out from under the finger about to tap one.
    val tileMenuApp = itemMenuId?.let { id -> layout.homeItems.firstOrNull { it.id == id }?.appKey?.let(appsByKey::get) }
    val dockMenuApp = dockSheetTarget?.let { slot ->
        slot.appKey?.let(appsByKey::get) ?: slot.folder?.takeIf { it.smart }?.appKeys?.firstOrNull()?.let(appsByKey::get)
    }
    val menuApp = appSheetTarget ?: tileMenuApp ?: dockMenuApp ?: folderAppMenu
    LaunchedEffect(menuApp?.key) {
        loadedShortcuts = null
        if (menuApp == null) return@LaunchedEffect
        // Apart from the wait: asking Android can't be cut short, so the wait has to be. An app that
        // takes too long gets its menu without shortcuts.
        val loading = async { vm.shortcuts(menuApp) }
        loadedShortcuts = menuApp.key to withTimeoutOrNull(SHORTCUTS_WAIT_MILLIS) { loading.await() }.orEmpty()
    }
    // Null while the menu has to wait; a menu that isn't an app's has none to wait for.
    val menuShortcuts = if (menuApp == null) {
        emptyList()
    } else {
        loadedShortcuts?.takeIf { (key, _) -> key == menuApp.key }?.second
    }

    // ---- window behaviour --------------------------------------------------------------------
    DisposableEffect(activity) {
        val owner = activity as? ComponentActivity ?: return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    accessibilityEnabled = VelaAccessibilityService.isEnabled
                    notificationAccess = VelaNotificationListener.isEnabled(context)
                }
                // Leaving home, or the screen going off, ends a temporary unlock (Loom's rule).
                Lifecycle.Event.ON_PAUSE -> {
                    vm.onLeftHome()
                    resizeFor = null
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    // Tablets always turn; a phone turns only with "Allow home screen rotation", as in Loom.
    val tablet = configuration.smallestScreenWidthDp >= 600
    LaunchedEffect(activity, settings.rotateHome, tablet) {
        activity?.requestedOrientation = if (settings.rotateHome || tablet) {
            ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    val calendarPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> vm.onCalendarPermission(granted) }

    // ---- actions -----------------------------------------------------------------------------
    fun launchSource(): LaunchSource? = lastTouch?.let { touch ->
        val half = iconPx / 2
        LaunchSource(
            view,
            Rect(touch.x.roundToInt() - half, touch.y.roundToInt() - half, touch.x.roundToInt() + half, touch.y.roundToInt() + half),
        )
    }

    fun closeFeed() {
        if (!feedOpen && feedAnim.value == 0f && feedDrag.value == null) return
        feedOpen = false
        scope.launch { feedAnim.animateTo(0f, FeedSpring) }
    }

    /**
     * Finishes a slide of the feed from wherever the finger left it, carrying on at the finger's
     * speed ([velocityX] in px/s), so the page never jumps or stops dead.
     */
    fun settleFeed(from: Float, open: Boolean, velocityX: Float = 0f) {
        val widthPx = with(density) { configuration.screenWidthDp.dp.toPx() }.coerceAtLeast(1f)
        scope.launch {
            feedAnim.snapTo(from.coerceIn(0f, 1f))
            feedDrag.value = null
            feedOpen = open
            feedAnim.animateTo(
                targetValue = if (open) 1f else 0f,
                animationSpec = FeedSpring,
                initialVelocity = velocityX / widthPx,
            )
        }
    }

    fun openDrawer() {
        closeFeed()
        drawer.open()
    }

    // An app dragged out of an open folder travels over the home screen the way one from the
    // drawer does: the same floating icon, and the home grid shows where it would land.
    // Over the bar at the top it can also be taken out of the folder, or uninstalled.
    fun startFolderCarry(app: AppEntry, point: Offset) {
        folderAppMenu = null
        drawerDragPos = point
        drawerDragApp = app
        dropBar.start(Carried(DragSource.FOLDER, app, removable = true, uninstallable = canUninstall(context, app)))
        dropBar.track(point)
    }

    fun moveFolderCarry(point: Offset) {
        drawerDragPos = point
        dropBar.track(point)
    }

    fun dropFolderCarry(
        app: AppEntry,
        removeFromFolder: () -> Unit,
        move: (page: Int, col: Int, row: Int) -> Unit,
    ) {
        val cell = externalDropCell
        drawerDragApp = null
        when (dropBar.finish(drawerDragPos)) {
            DropAction.REMOVE -> removeFromFolder()
            DropAction.UNINSTALL -> uninstallApp(context, app)
            null -> if (cell != null) move(pagerState.targetPage, cell.first, cell.second)
        }
    }

    fun cancelFolderCarry() {
        drawerDragApp = null
        dropBar.finish(null)
    }

    fun openOverlay(target: Overlay, fromSettings: Boolean) {
        overlayReturnsToSettings = fromSettings
        overlay = target
    }

    fun closeOverlay() {
        overlay = if (overlayReturnsToSettings) Overlay.SETTINGS else Overlay.NONE
        overlayReturnsToSettings = false
    }

    /** Back: closes the one thing on top. Says whether there was anything to close. */
    fun closeTopmost(): Boolean {
        when {
            readerArticle != null -> readerArticle = null
            overlay != Overlay.NONE -> closeOverlay()
            renamingApp != null -> renamingApp = null
            tabsFor != null -> tabsFor = null
            movePageFor != null -> movePageFor = null
            resizeFor != null -> resizeFor = null
            renameFolderFor != null -> renameFolderFor = null
            folderAppMenu != null -> folderAppMenu = null
            folderTargetId != null -> folderTargetId = null
            dockFolderId != null -> dockFolderId = null
            itemMenuId != null -> itemMenuId = null
            homeMenuOpen -> homeMenuOpen = false
            appSheetTarget != null -> appSheetTarget = null
            dockSheetTarget != null -> dockSheetTarget = null
            widgetPickerTarget != null -> widgetPickerTarget = null
            drawer.isOpen -> drawer.close()
            feedOpen -> closeFeed()
            else -> return false
        }
        return true
    }

    /** Home: closes everything, however much is open. Says whether anything was. */
    fun closeEverything(): Boolean {
        if (drawerDragApp != null) {
            drawerDragApp = null
            dropBar.finish(null)
        }
        var any = false
        while (closeTopmost()) any = true
        return any
    }

    fun launch(entry: AppEntry) {
        val source = launchSource()
        drawer.close()
        appSheetTarget = null
        closeFeed()
        launchApp(context, entry, source)
    }

    fun lockScreen() {
        if (!VelaAccessibilityService.lockScreen()) toast(UiText.Res(R.string.msg_gestures_lock))
    }

    LaunchedEffect(feedOpen) { if (feedOpen) vm.onFeedOpened() }
    // Turned off while it is open behind Home settings, it must not still be there afterwards.
    LaunchedEffect(settings.feedEnabled) { if (!settings.feedEnabled) closeFeed() }
    LaunchedEffect(vm) {
        vm.homePresses.collect { onHome ->
            // As in Loom: Home closes what is open, and with nothing open goes to the first page.
            if (!closeEverything() && onHome) {
                scope.launch { pagerState.animateScrollToPage(0, animationSpec = PageSpring) }
            }
        }
    }
    // Opening Vela's icon in an app list while Vela already is the home app shows its settings.
    LaunchedEffect(vm) {
        vm.settingsRequests.collect {
            vm.settingsRequestHandled()
            closeEverything()
            openOverlay(Overlay.SETTINGS, fromSettings = false)
        }
    }

    BackHandler(
        enabled = overlay != Overlay.NONE || folderTargetId != null || dockFolderId != null ||
            itemMenuId != null || homeMenuOpen || appSheetTarget != null || dockSheetTarget != null ||
            folderAppMenu != null ||
            renamingApp != null || widgetPickerTarget != null || drawer.isOpen || feedOpen || resizeFor != null ||
            readerArticle != null,
    ) { closeTopmost() }

    // ---- layout ------------------------------------------------------------------------------
    // Read only while drawing (see FeedPanel), so the feed sliding never recomposes this screen.
    val feedFraction: () -> Float = { feedDrag.value ?: feedAnim.value }
    val drawerShown by remember { derivedStateOf { drawer.fraction > 0.002f } }
    // Building the drawer takes longer than a frame, which showed as a stutter as it was pulled up.
    // So it is built once the home screen has settled, and then kept, out of sight, for next time.
    var drawerReady by remember { mutableStateOf(false) }
    val appsKnown = apps.isNotEmpty()
    LaunchedEffect(appsKnown) {
        if (appsKnown) {
            delay(DRAWER_BUILD_DELAY_MILLIS)
            drawerReady = true
        }
    }
    // An article goes with the feed it was opened in, however the feed was closed.
    LaunchedEffect(Unit) {
        snapshotFlow { feedFraction() > 0.002f }.collect { shown ->
            vm.onFeedShown(shown)
            if (!shown) readerArticle = null
        }
    }
    // Behind the status bar is the wallpaper until a panel covers it; then its icons have to suit
    // the panel. The feed counts from halfway in and the drawer once it's nearly up, as in Loom.
    val panelOverBars by remember {
        derivedStateOf {
            overlay != Overlay.NONE || feedFraction() > 0.5f || drawer.fraction * (1f - drawerSlide) > 0.9f ||
                (widgetPickerTarget != null && pickerDrag == null)
        }
    }
    // Widgets that turn their pictures rest while there is nothing to be seen of them.
    val homeCovered by remember {
        derivedStateOf {
            overlay != Overlay.NONE || feedFraction() >= 1f || drawer.fraction * (1f - drawerSlide) >= 1f ||
                (widgetPickerTarget != null && pickerDrag == null)
        }
    }
    LaunchedEffect(homeCovered) { binder.host.homeCovered = homeCovered }
    val darkTheme = isSystemInDarkTheme()
    LaunchedEffect(panelOverBars, darkTheme) { onBarIcons(if (panelOverBars) !darkTheme else null) }
    var drawerHeightPx by remember { mutableFloatStateOf(0f) }
    val sheetsOpen = appSheetTarget != null || dockSheetTarget != null || widgetPickerTarget != null ||
        folderTargetId != null || dockFolderId != null || itemMenuId != null || homeMenuOpen ||
        renamingApp != null

    Box(
        Modifier
            .fillMaxSize()
            // Notes where each touch starts, without taking it, for the launch animation.
            .pointerInput(Unit) {
                awaitEachGesture {
                    lastTouch = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position
                    binder.host.touchBegan()
                }
            }
            .homeGestures(
                enabled = !drawer.isOpen && !feedOpen && overlay == Overlay.NONE && !sheetsOpen && !resizing,
                // Turned off, it mustn't take the swipe at all: even one that opens nothing hands the
                // finger's speed to the slide, which carried the feed a little way in and back.
                feedAllowed = currentPage == 0 && settings.feedEnabled,
                onPageDrag = { dx ->
                    resizeFor = null
                    pagerState.dispatchRawDelta(-dx)
                },
                onPageSettle = { velocityX ->
                    // Where the pages are now, as a page number with a fraction; a flick goes on
                    // to the next page in its direction, anything else to the nearest one.
                    val position = pagerState.currentPage + pagerState.currentPageOffsetFraction
                    val target = when {
                        velocityX < -FLING_VELOCITY -> floor(position).toInt() + 1
                        velocityX > FLING_VELOCITY -> ceil(position).toInt() - 1
                        else -> position.roundToInt()
                    }.coerceIn(0, pageCount - 1)
                    scope.launch { pagerState.animateScrollToPage(target, animationSpec = PageSpring) }
                },
                onFeedProgress = { progress -> feedDrag.value = progress },
                onFeedSettle = { progress, velocityX ->
                    val open = when {
                        velocityX > FLING_VELOCITY -> true
                        velocityX < -FLING_VELOCITY -> false
                        else -> progress > 0.3f
                    }
                    settleFeed(progress, open = open, velocityX = velocityX)
                },
                dockTop = if (dockBounds.height > 0f) dockBounds.top else null,
                onDrawerDrag = { dropPx, heightPx -> drawer.drag(dropPx, heightPx) },
                onDrawerSettle = { velocityY -> drawer.endDrag(velocityY) },
                onSwipeDown = {
                    if (settings.swipeDownNotifications && !VelaAccessibilityService.openNotifications()) {
                        toast(UiText.Res(R.string.msg_gestures_notifications))
                    }
                },
                ownsVertical = { binder.host.fingerOnList },
            ),
    ) {
        FromTheLeft {
            HomeSurface(
                dockSlots = layout.dockSlots,
                homeItems = layout.homeItems,
                appsByKey = appsByKey,
                grid = grid,
                iconSize = iconSizes.home,
                locked = homeLocked,
                showLabels = settings.showHomeLabels,
                showDots = settings.notificationDots,
                dots = { if (settings.notificationDots) notifiedPackages else emptySet() },
                pages = pageCount,
                pagerState = pagerState,
                onLaunch = { entry -> launch(entry) },
                onLongPressDock = { slot ->
                    buzz()
                    dockSheetTarget = slot
                },
                onReorderDock = vm::moveDockSlotTo,
                onFoldDock = vm::foldDockSlots,
                onOpenDockFolder = { slot -> dockFolderId = slot.id },
                onMoveDockToHome = { slotId, col, row -> vm.moveDockToHome(slotId, pagerState.targetPage, col, row) },
                onFoldHomeIntoDock = vm::foldHomeIntoDock,
                onMoveHomeToDock = vm::moveHomeToDock,
                onDockBounds = { dockBounds = it },
                externalDragPoint = {
                    when {
                        drawerDragApp != null -> drawerDragPos
                        pickerDrag != null -> pickerDragPos
                        else -> null
                    }
                },
                externalDragSpan = { pickerDrag?.let { binder.spanFor(it.info) } },
                pageKey = layout::pageId,
                onExternalDropCell = { externalDropCell = it },
                onExternalDockSpot = { externalDockSpot = it },
                onOpenDrawer = { openDrawer() },
                onOpenFolder = { item -> folderTargetId = item.id },
                onDropItem = vm::dropHomeItem,
                onLongPressItem = { item ->
                    buzz()
                    itemMenuId = item.id
                },
                onLongPressEmpty = {
                    buzz()
                    homeMenuOpen = true
                },
                onDoubleTapEmpty = { if (settings.doubleTapLock) lockScreen() },
                onRemoveItem = { id ->
                    if (!vm.refuseWhenLocked()) {
                        layout.homeItems.firstOrNull { it.id == id }?.let { binder.release(it.appWidgetId) }
                        vm.removeHomeItem(id)
                    }
                },
                onLaunchShortcut = { item -> vm.launchPinned(item, launchSource()) },
                // Picking an icon up to move it closes its menu, as in other launchers.
                onDragBegan = {
                    itemMenuId = null
                    dockSheetTarget = null
                    resizeFor = null
                },
                dropBar = dropBar,
                canUninstall = { app -> canUninstall(context, app) },
                onUninstall = { app -> uninstallApp(context, app) },
                resizingId = resizeFor,
                onResizeWidget = { item, block -> vm.resizeWidget(item.id, block) },
                onResizeDone = { resizeFor = null },
                // As in Loom, a widget just moved can be resized straight away.
                onWidgetDropped = { item -> resizeFor = item.id },
                onNewPage = { draggedId ->
                    val pages = pagerState.pageCount
                    canAddPageFor(layout.homeItems, pages, draggedId).also { add -> if (add) dragPages = pages + 1 }
                },
                onDragOver = {
                    if (dragPages > 0) {
                        // What was dropped there takes a moment to be saved; then the page is a real one.
                        withTimeoutOrNull(DropConfirmMillis) { snapshotFlow { layout.pageCount }.first { it >= dragPages } }
                        val last = layout.pageCount - 1
                        if (pagerState.targetPage > last) {
                            // Apart from this, which a new drag cuts short: a page must not stop halfway.
                            scope.launch { pagerState.animateScrollToPage(last, animationSpec = PageSpring) }.join()
                        }
                        dragPages = 0
                    }
                },
                onRemoveDockSlot = { slot ->
                    val key = slot.appKey
                    if (key != null) vm.removeFromDock(key) else vm.removeDockFolder(slot.id)
                },
                shortcutIcon = { item -> shortcutIcons[item.id] },
                widget = { item ->
                    if (item.appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                        val info = remember(item.widgetProvider, packagesRevision) { binder.providerFor(item.widgetProvider) }
                        WidgetPlaceholder(
                            label = info?.loadLabel(context.packageManager),
                            onSetUp = {
                                if (info != null) {
                                    binder.bind(info, WidgetTarget.Placeholder(item.id))
                                } else {
                                    toast(UiText.Res(R.string.msg_widget_provider_gone))
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        CompositionLocalProvider(LocalLayoutDirection provides readingDirection) {
                            HomeWidgetView(host = binder.host, manager = binder.manager, widgetId = item.appWidgetId)
                        }
                    }
                },
            )
        }

        // Stories, marks and the calendar change often, mostly while the feed is shut.
        Apart {
            FeedPanel(
                fraction = feedFraction,
                agenda = agenda,
                hasCalendar = hasCalendar,
                feedState = feedState,
                sources = layout.feeds,
                starred = marks.starred,
                read = marks.read,
                largeImages = settings.feedLargeImages,
                widgetFirst = settings.feedWidgetFirst,
                widgetSlot = {
                    WidgetSlot(
                        host = binder.host,
                        manager = binder.manager,
                        widgetId = layout.feedWidgetId,
                        error = binder.feedError?.resolve(context),
                        heightDp = settings.feedWidgetHeight,
                        onHeightChange = { height -> vm.edit { setFeedWidgetHeight(height) } },
                        onPick = { widgetPickerTarget = WidgetTarget.Feed },
                        onClear = { binder.clearFeed(layout.feedWidgetId) },
                    )
                },
                onRefresh = vm::refreshFeed,
                onGrantCalendar = { calendarPermission.launch(Manifest.permission.READ_CALENDAR) },
                onManageSources = { openOverlay(Overlay.SOURCES, fromSettings = false) },
                onOpenLink = { link -> openExternal(context, link) },
                onOpenArticle = { item -> readerArticle = item },
                onSetStar = { id, star -> feedState.items.firstOrNull { it.id == id }?.let { vm.setStarred(it, star) } },
                onSetRead = { id, isRead -> feedState.items.firstOrNull { it.id == id }?.let { vm.setRead(it, isRead) } },
                // Inside the feed's sheet, as in Loom, so it has the same corners and slides out with it.
                article = readerArticle?.let { article ->
                    {
                        ArticleReaderScreen(
                            item = article,
                            textScale = FEED_TEXT_SCALES.getOrElse(settings.feedTextSize) { 1f },
                            starred = article.id in marks.starred,
                            read = article.id in marks.read,
                            onClose = { readerArticle = null },
                            onOpenOriginal = { article.link?.let { link -> openExternal(context, link) } },
                            onSetStar = { star -> vm.setStarred(article, star) },
                            onSetRead = { isRead -> vm.setRead(article, isRead) },
                            feedText = vm::feedText,
                            onShare = { article.link?.let { link -> shareLink(context, article.title, link) } },
                        )
                    }
                },
                // Swiping left on the feed slides it back out, the way it was pulled in.
                modifier = Modifier.feedSlideToClose(
                    enabled = feedOpen,
                    onProgress = { progress -> feedDrag.value = progress },
                    onSettle = { close, velocityX ->
                        settleFeed(feedDrag.value ?: feedAnim.value, open = !close, velocityX = velocityX)
                    },
                ),
            )
        }

        // Drawn while any of it is on screen; its position is the only state involved.
        if (drawerShown) {
            // It fades with the drawer when an app is carried out, to show the desktop to drop it on.
            Box(
                Modifier
                    .fillMaxSize()
                    .sheetBackdrop(MaterialTheme.colorScheme.surfaceDim) { drawer.fraction * (1f - drawerSlide) },
            )
        }
        if (drawerShown || drawerReady) {
            Box(
                // Fading keeps the tiles in place, so a drag that started on one keeps reporting
                // positions that line up with the desktop behind it.
                Modifier
                    .fillMaxSize()
                    // Shut, it is laid out but not put anywhere: not drawn, touched or read out.
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) { if (drawerShown) placeable.place(0, 0) }
                    }
                    .onSizeChanged { drawerHeightPx = it.height.toFloat() }
                    .graphicsLayer {
                        translationY = size.height * (1f - drawer.fraction)
                        alpha = 1f - drawerSlide
                    },
            ) {
                AppDrawer(
                    shown = drawerShown,
                    apps = apps,
                    tabs = layout.tabs,
                    activeTabId = layout.activeTabId,
                    drawerColumns = grid.drawerColumns,
                    iconSize = iconSizes.drawer,
                    hiddenKeys = layout.hiddenKeys,
                    profiles = profiles,
                    onSetProfilePaused = vm::setProfilePaused,
                    onSelectTab = vm::selectTab,
                    onAddTab = { name -> vm.addTab(name, select = true) },
                    onAddToTab = { tabId ->
                        tabsStartId = tabId
                        openOverlay(Overlay.TABS, fromSettings = false)
                    },
                    onOpenSettings = { openOverlay(Overlay.SETTINGS, fromSettings = false) },
                    onLaunch = { entry -> launch(entry) },
                    onLongPressApp = { app ->
                        buzz()
                        appSheetTarget = app
                    },
                    onDragStart = { app, position ->
                        appSheetTarget = null
                        if (!homeLocked) {
                            drawerDragPos = position
                            drawerDragApp = app
                            // From the drawer there is nothing to remove it from: Uninstall only.
                            dropBar.start(
                                Carried(DragSource.DRAWER, app, removable = false, uninstallable = canUninstall(context, app)),
                            )
                        }
                    },
                    onDragMove = { position ->
                        drawerDragPos = position
                        dropBar.track(position)
                    },
                    onDragEnd = { app ->
                        val cell = externalDropCell
                        val dockSpot = externalDockSpot
                        drawerDragApp = null
                        if (dropBar.finish(drawerDragPos) == DropAction.UNINSTALL) {
                            uninstallApp(context, app)
                        } else if (dockSpot != null) {
                            vm.dropAppOnDock(app, dockSpot) { drawer.close() }
                        } else if (cell != null) {
                            vm.dropAppFromDrawer(app, pagerState.targetPage, cell.first, cell.second) { drawer.close() }
                        }
                    },
                    // A pull carries the drawer one pixel for one pixel of finger, from wherever
                    // it already is, and letting go settles it from there.
                    onPullDrag = { dropPx, heightPx -> drawer.drag(dropPx, heightPx) },
                    onPullEnd = { velocity -> drawer.endDrag(velocity) },
                    // The drawer sits this far down the screen: its touches are measured with it
                    // added back, so a pull follows the finger exactly.
                    slideOffsetPx = { drawerHeightPx * (1f - drawer.fraction) },
                    onClose = { drawer.close() },
                )
            }
        }

        FromTheLeft {
            Box(Modifier.fillMaxSize().zIndex(20f)) {
                drawerDragApp?.let { app ->
                    Box(
                        Modifier
                            .offset {
                                IntOffset(
                                    (drawerDragPos.x - ghostHalfPx).roundToInt(),
                                    (drawerDragPos.y - ghostHalfPx).roundToInt(),
                                )
                            }
                            .size(iconSizes.drawer)
                            .zIndex(20f),
                    ) {
                        AppIcon(app, Modifier.fillMaxSize())
                    }
                }
            }
        }

        FromTheLeft { DropBar(dropBar, Modifier.align(Alignment.TopCenter)) }

        AnimatedVisibility(
            visible = overlay == Overlay.TABS,
            enter = fadeIn(tween(160)) + slideInHorizontally { it / 4 },
            exit = fadeOut(tween(120)) + slideOutHorizontally { it / 4 },
        ) {
            TabEditorScreen(
                tabs = layout.tabs,
                // Private Space apps stay out of tabs, as Android asks of launchers.
                apps = apps.filter { it.profileKind != ProfileKind.PRIVATE },
                onBack = { closeOverlay() },
                onCreate = { name -> vm.addTab(name, select = false) },
                onRename = { tab, name -> vm.renameTab(tab.id, name) },
                onDelete = { tab -> vm.deleteTab(tab.id) },
                onToggleApp = vm::toggleTab,
                onReorder = vm::reorderTabs,
                startTabId = tabsStartId,
            )
        }

        AnimatedVisibility(
            visible = overlay == Overlay.SOURCES,
            enter = fadeIn(tween(160)) + slideInHorizontally { it / 4 },
            exit = fadeOut(tween(120)) + slideOutHorizontally { it / 4 },
        ) {
            FeedSourcesScreen(
                feeds = layout.feeds,
                onBack = { closeOverlay() },
                onAdd = vm::addFeed,
                onRemove = { feed -> vm.removeFeed(feed.id) },
                onSetFolder = { feed, folder -> vm.setFeedFolder(feed.id, folder) },
                onRename = { feed, name -> vm.renameFeed(feed.id, name) },
                onRestoreDefaults = vm::restoreDefaultFeeds,
                onImportOpml = vm::importOpml,
                onExportOpml = vm::exportOpml,
            )
        }

        AnimatedVisibility(
            visible = overlay == Overlay.SETTINGS,
            enter = fadeIn(tween(160)) + slideInHorizontally { it / 4 },
            exit = fadeOut(tween(120)) + slideOutHorizontally { it / 4 },
        ) {
            SettingsScreen(
                vm = vm,
                settings = settings,
                layout = layout,
                notificationAccess = notificationAccess,
                accessibilityEnabled = accessibilityEnabled,
                onOpenNotificationAccess = { VelaNotificationListener.requestAccess(context) },
                onOpenAccessibility = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                },
                onEditTabs = {
                    tabsStartId = null
                    openOverlay(Overlay.TABS, fromSettings = true)
                },
                onManageFeeds = { openOverlay(Overlay.SOURCES, fromSettings = true) },
                onImportBackup = { uri -> vm.importBackup(uri) { ids -> ids.forEach(binder::release) } },
                onBack = { overlay = Overlay.NONE },
            )
        }

        folderTargetId?.let { id ->
            layout.homeItems.firstOrNull { it.id == id }?.folder?.let { model ->
                FolderCard(
                    folderId = id,
                    iconSize = iconSizes.home,
                    folder = model,
                    appsByKey = appsByKey,
                    onLaunch = { app -> launch(app) },
                    onLongPressApp = { app ->
                        buzz()
                        folderAppMenu = app
                    },
                    onSetSmart = { smart ->
                        // Loom closes the folder when cover mode changes, so the new look shows.
                        folderTargetId = null
                        vm.setHomeFolderSmart(id, smart)
                    },
                    onRename = { name -> vm.renameHomeFolder(id, name) },
                    onDeleteFolder = {
                        if (!homeLocked) folderTargetId = null
                        vm.removeHomeItem(id)
                    },
                    onDismiss = { folderTargetId = null },
                    canDrag = !homeLocked,
                    onPickedUp = { folderAppMenu = null },
                    onReorder = { keys -> vm.reorderFolder(id, inDock = false, appKeys = keys) },
                    onCarryOut = { app, point -> startFolderCarry(app, point) },
                    onCarryMove = { point -> moveFolderCarry(point) },
                    onCarryEnd = { app ->
                        dropFolderCarry(
                            app,
                            removeFromFolder = { vm.removeAppFromHomeFolder(id, app.key) },
                        ) { page, col, row -> vm.moveFolderAppToHome(id, false, app, page, col, row) }
                        folderTargetId = null
                    },
                    onCarryCancel = { cancelFolderCarry() },
                )
            }
        }

        dockFolderId?.let { id ->
            layout.dockSlots.firstOrNull { it.id == id }?.folder?.let { model ->
                val dockIndex = layout.dockSlots.indexOfFirst { it.id == id }
                FolderCard(
                    folderId = id,
                    iconSize = iconSizes.home,
                    folder = model,
                    appsByKey = appsByKey,
                    onLaunch = { app -> launch(app) },
                    onLongPressApp = { app ->
                        buzz()
                        folderAppMenu = app
                    },
                    onSetSmart = { smart ->
                        dockFolderId = null
                        vm.updateDockFolder(id) { folder -> folder.copy(smart = smart) }
                    },
                    onRename = { name -> vm.updateDockFolder(id) { folder -> folder.copy(name = name) } },
                    onDeleteFolder = {
                        dockFolderId = null
                        vm.removeDockFolder(id)
                    },
                    onMoveLeft = if (dockIndex > 0) {
                        {
                            dockFolderId = null
                            vm.moveDockSlot(id, -1)
                        }
                    } else {
                        null
                    },
                    onMoveRight = if (dockIndex >= 0 && dockIndex < layout.dockSlots.size - 1) {
                        {
                            dockFolderId = null
                            vm.moveDockSlot(id, 1)
                        }
                    } else {
                        null
                    },
                    onDismiss = { dockFolderId = null },
                    canDrag = !homeLocked,
                    onPickedUp = { folderAppMenu = null },
                    onReorder = { keys -> vm.reorderFolder(id, inDock = true, appKeys = keys) },
                    onCarryOut = { app, point -> startFolderCarry(app, point) },
                    onCarryMove = { point -> moveFolderCarry(point) },
                    onCarryEnd = { app ->
                        dropFolderCarry(
                            app,
                            removeFromFolder = { vm.removeFromDock(app.key) },
                        ) { page, col, row -> vm.moveFolderAppToHome(id, true, app, page, col, row) }
                        dockFolderId = null
                    },
                    onCarryCancel = { cancelFolderCarry() },
                )
            }
        }

        folderAppMenu?.takeIf { menuShortcuts != null }?.let { app ->
            FolderAppMenu(
                anchor = lastTouch,
                shortcuts = menuShortcuts.orEmpty(),
                onShortcut = { shortcut ->
                    folderAppMenu = null
                    launchShortcut(context, shortcut, launchSource())
                },
                onAppInfo = {
                    folderAppMenu = null
                    openAppInfo(context, app)
                },
                onRemoveFromFolder = {
                    folderAppMenu = null
                    val homeFolder = folderTargetId
                    val dockFolder = dockFolderId
                    when {
                        homeFolder != null -> {
                            // The last app takes the folder with it, so the card goes too.
                            val size = layout.homeItems.firstOrNull { it.id == homeFolder }?.folder?.appKeys?.size ?: 0
                            if (!homeLocked && size <= 1) folderTargetId = null
                            vm.removeAppFromHomeFolder(homeFolder, app.key)
                        }
                        dockFolder != null -> {
                            val size = layout.dockSlots.firstOrNull { it.id == dockFolder }?.folder?.appKeys?.size ?: 0
                            if (size <= 1) dockFolderId = null
                            vm.removeFromDock(app.key)
                        }
                    }
                },
                onDismiss = { folderAppMenu = null },
            )
        }

        itemMenuId?.takeIf { menuShortcuts != null }?.let { id -> layout.homeItems.firstOrNull { it.id == id } }?.let { item ->
            val app = item.appKey?.let { appsByKey[it] }
            val placeholderInfo = if (item.kind == HomeItemKind.WIDGET && item.appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                binder.providerFor(item.widgetProvider)
            } else {
                null
            }
            HomeItemMenu(
                anchor = lastTouch,
                item = item,
                hasApp = app != null,
                shortcuts = menuShortcuts.orEmpty(),
                pageCount = pageCount,
                onShortcut = { shortcut ->
                    itemMenuId = null
                    launchShortcut(context, shortcut, launchSource())
                },
                onOpenFolder = {
                    itemMenuId = null
                    folderTargetId = item.id
                },
                onRenameFolder = {
                    itemMenuId = null
                    renameFolderFor = item.id
                },
                onSetCover = { cover ->
                    itemMenuId = null
                    vm.setHomeFolderSmart(item.id, cover)
                },
                onResize = {
                    itemMenuId = null
                    if (!vm.refuseWhenLocked()) resizeFor = item.id
                },
                onSetUpWidget = placeholderInfo?.let { info ->
                    {
                        itemMenuId = null
                        binder.bind(info, WidgetTarget.Placeholder(item.id))
                    }
                },
                onMovePage = {
                    itemMenuId = null
                    movePageFor = item.id
                },
                onAppInfo = {
                    itemMenuId = null
                    app?.let { openAppInfo(context, it) }
                },
                onRemove = {
                    itemMenuId = null
                    if (!vm.refuseWhenLocked()) {
                        binder.release(item.appWidgetId)
                        vm.removeHomeItem(item.id)
                    }
                },
                onDismiss = { itemMenuId = null },
            )
        }

        movePageFor?.let { id ->
            MovePageDialog(
                pageCount = pageCount,
                current = layout.homeItems.firstOrNull { it.id == id }?.page ?: currentPage,
                onPick = { page ->
                    movePageFor = null
                    vm.moveItemToPage(id, page)
                },
                onDismiss = { movePageFor = null },
            )
        }

        renameFolderFor?.let { id -> layout.homeItems.firstOrNull { it.id == id }?.folder }?.let { folder ->
            NameFolderDialog(
                initial = folder.name,
                onSave = { name ->
                    renameFolderFor?.let { vm.renameHomeFolder(it, name) }
                    renameFolderFor = null
                },
                onDismiss = { renameFolderFor = null },
            )
        }

        if (homeMenuOpen) {
            HomeMenu(
                anchor = lastTouch,
                locked = homeLocked,
                lockEnabled = settings.homeLock,
                onAddWidget = {
                    homeMenuOpen = false
                    if (!vm.refuseWhenLocked()) widgetPickerTarget = WidgetTarget.Home
                },
                onWallpaper = {
                    homeMenuOpen = false
                    if (!openWallpaperPicker(context)) toast(UiText.Res(R.string.msg_no_wallpaper_picker))
                },
                onOpenDrawer = {
                    homeMenuOpen = false
                    openDrawer()
                },
                onOpenSettings = {
                    homeMenuOpen = false
                    openOverlay(Overlay.SETTINGS, fromSettings = false)
                },
                onLock = {
                    homeMenuOpen = false
                    vm.setHomeLock(true)
                },
                onUnlockForNow = {
                    homeMenuOpen = false
                    vm.unlockForNow()
                },
                onDismiss = { homeMenuOpen = false },
            )
        }

        widgetPickerTarget?.let { target ->
            // Unseen while a widget is carried out of it, but still there: the finger is on it.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = pickerFade }) {
                WidgetPickerScreen(
                    manager = binder.manager,
                    hasWidget = target == WidgetTarget.Feed && layout.feedWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID,
                    revision = packagesRevision,
                    subtitle = stringResource(
                        if (target == WidgetTarget.Feed) R.string.widget_picker_feed else R.string.widget_picker_home,
                    ),
                    onSelect = { info ->
                        widgetPickerTarget = null
                        binder.bind(info, target)
                    },
                    carry = if (target != WidgetTarget.Home) {
                        null
                    } else {
                        WidgetCarryEvents(
                            onPickUp = { widget, finger ->
                                buzz()
                                externalDropCell = null
                                pickerDragPos = finger
                                pickerDrag = widget
                            },
                            onCarry = { finger -> pickerDragPos = finger },
                            onLetGo = {
                                val info = pickerDrag?.info
                                val cell = externalDropCell
                                pickerDrag = null
                                widgetPickerTarget = null
                                if (info != null && cell != null) {
                                    binder.bind(info, WidgetTarget.Cell(pagerState.targetPage, cell.first, cell.second))
                                } else {
                                    toast(UiText.Res(R.string.msg_widget_no_room))
                                }
                            },
                        )
                    },
                    onRemove = {
                        if (target == WidgetTarget.Feed) {
                            binder.clearFeed(layout.feedWidgetId)
                            widgetPickerTarget = null
                        }
                    },
                    onDismiss = { widgetPickerTarget = null },
                )
            }
        }

        pickerDrag?.let { widget ->
            Canvas(Modifier.fillMaxSize().zIndex(20f)) {
                translate(pickerDragPos.x - widget.size.width / 2f, pickerDragPos.y - widget.size.height / 2f) {
                    drawLayer(widget.picture)
                }
            }
        }

        appSheetTarget?.takeIf { menuShortcuts != null }?.let { target ->
            val onHome = layout.homeItems.any { item ->
                item.appKey == target.key || item.folder?.appKeys?.contains(target.key) == true
            }
            val inDock = target.key in dockAppKeys(layout.dockSlots)
            DrawerAppMenu(
                anchor = lastTouch,
                shortcuts = menuShortcuts.orEmpty(),
                isOnHome = onHome,
                isOnDock = inDock,
                isHidden = target.key in layout.hiddenKeys,
                onShortcut = { shortcut ->
                    appSheetTarget = null
                    launchShortcut(context, shortcut, launchSource())
                },
                onAddToHome = {
                    appSheetTarget = null
                    vm.addToHome(target, currentPage) { page -> pendingPage = page }
                },
                onToggleDock = {
                    appSheetTarget = null
                    vm.toggleDock(target)
                },
                onTabs = {
                    appSheetTarget = null
                    tabsFor = target
                },
                onRename = {
                    appSheetTarget = null
                    renamingApp = target
                },
                onToggleHidden = {
                    appSheetTarget = null
                    vm.setHidden(target, target.key !in layout.hiddenKeys)
                },
                onAppInfo = {
                    appSheetTarget = null
                    openAppInfo(context, target)
                },
                onDismiss = { appSheetTarget = null },
            )
        }

        tabsFor?.let { entry ->
            TabsDialog(
                entry = entry,
                tabs = layout.tabs,
                onToggle = { tabId -> vm.toggleTab(tabId, entry.tabKey) },
                onDismiss = { tabsFor = null },
            )
        }

        dockSheetTarget?.takeIf { menuShortcuts != null }?.let { slot ->
            val dockIndex = layout.dockSlots.indexOfFirst { it.id == slot.id }
            val folder = slot.folder
            val app = slot.appKey?.let(appsByKey::get)
            DockItemMenu(
                anchor = lastTouch,
                folderName = folder?.name,
                shortcuts = menuShortcuts.orEmpty(),
                onShortcut = { shortcut ->
                    dockSheetTarget = null
                    launchShortcut(context, shortcut, launchSource())
                },
                onOpenFolder = if (folder != null) {
                    {
                        dockSheetTarget = null
                        dockFolderId = slot.id
                    }
                } else {
                    null
                },
                onMoveLeft = if (dockIndex > 0) {
                    {
                        dockSheetTarget = null
                        vm.moveDockSlot(slot.id, -1)
                    }
                } else {
                    null
                },
                onMoveRight = if (dockIndex >= 0 && dockIndex < layout.dockSlots.size - 1) {
                    {
                        dockSheetTarget = null
                        vm.moveDockSlot(slot.id, 1)
                    }
                } else {
                    null
                },
                onAppInfo = app?.let { entry ->
                    {
                        dockSheetTarget = null
                        openAppInfo(context, entry)
                    }
                },
                onRemove = {
                    dockSheetTarget = null
                    if (folder != null) vm.removeDockFolder(slot.id) else slot.appKey?.let(vm::removeFromDock)
                },
                removeLabel = stringResource(if (folder != null) R.string.remove_folder_from_dock else R.string.remove_from_dock),
                onDismiss = { dockSheetTarget = null },
            )
        }

        renamingApp?.let { entry ->
            RenameAppDialog(
                entry = entry,
                customName = layout.labels[entry.key],
                onSave = { name ->
                    renamingApp = null
                    vm.setLabel(entry, name)
                },
                onDismiss = { renamingApp = null },
            )
        }
    }
}
