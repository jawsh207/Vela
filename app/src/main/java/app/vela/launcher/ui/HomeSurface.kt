/**
 * The home layer: wallpaper, the desktop grid and the dock.
 *
 * The wallpaper is left visible on purpose: apps live one gesture up, the feed one gesture to the
 * right, and everything you pin sits on the grid. The grid's shape, the dock's size and whether the
 * layout can be edited all come from Home settings.
 */
package app.vela.launcher.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.interaction.MutableInteractionSource
import app.vela.launcher.data.ProfileKind
import app.vela.launcher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.CellBlock
import app.vela.launcher.data.DockPlaces
import app.vela.launcher.data.DockSlot
import app.vela.launcher.data.DockSpot
import app.vela.launcher.data.GridConfig
import app.vela.launcher.data.HomeItem
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import app.vela.launcher.data.HomeItemKind
import app.vela.launcher.data.moveKeyTo
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring

/** The home screen's pages, page dots and dock, over the wallpaper. */
@Composable
fun HomeSurface(
    dockSlots: List<DockSlot>,
    homeItems: List<HomeItem>,
    appsByKey: Map<String, AppEntry>,
    grid: GridConfig,
    locked: Boolean,
    showLabels: Boolean,
    showDots: Boolean,
    dots: () -> Set<String>,
    pages: Int,
    /**
     * The pages' position, owned by the screen so the home gesture can move them with the finger
     * and settle them with a spring.
     */
    pagerState: PagerState,
    onLaunch: (AppEntry) -> Unit,
    onLongPressDock: (DockSlot) -> Unit,
    onReorderDock: (String, String) -> Unit,
    onFoldDock: (String, String) -> Unit,
    onOpenDockFolder: (DockSlot) -> Unit,
    /** A dock slot dropped onto the desktop grid, at that cell of the current page. */
    onMoveDockToHome: (slotId: String, col: Int, row: Int) -> Unit,
    /** A desktop tile dropped right on a dock icon, which folds the two into a dock folder. */
    onFoldHomeIntoDock: (itemId: String, slotId: String) -> Unit,
    /** A desktop shortcut dropped into the dock at that index. */
    onMoveHomeToDock: (itemId: String, index: Int) -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenFolder: (HomeItem) -> Unit,
    onDropItem: (String, Int, Int, Int) -> Unit,
    onLongPressItem: (HomeItem) -> Unit,
    onLongPressEmpty: () -> Unit,
    onDoubleTapEmpty: () -> Unit,
    onRemoveItem: (String) -> Unit,
    widget: @Composable (HomeItem) -> Unit,
    /** A shortcut being dragged out of the drawer, in window coordinates. */
    externalDragPoint: () -> Offset? = { null },
    onExternalDropCell: (Pair<Int, Int>?) -> Unit = {},
    /** Where on the dock an app from the drawer would land; null while it isn't over the dock. */
    onExternalDockSpot: (DockSpot?) -> Unit = {},
    /** The dock's bounds in window coordinates, so the gesture layer can leave it out. */
    onDockBounds: (Rect) -> Unit = {},
    /** Starts a pinned shortcut that was tapped. */
    onLaunchShortcut: (HomeItem) -> Unit = {},
    /** A pinned shortcut's icon, when the app still publishes it. */
    shortcutIcon: (HomeItem) -> ImageBitmap? = { null },
    /** A tile or dock icon was picked up to move, so any long-press menu should close. */
    onDragBegan: () -> Unit = {},
    /** The bar at the top that dragged icons can be dropped on to remove or uninstall. */
    dropBar: DropBarState? = null,
    canUninstall: (AppEntry) -> Boolean = { false },
    onUninstall: (AppEntry) -> Unit = {},
    /** A dock slot dropped on Remove. */
    onRemoveDockSlot: (DockSlot) -> Unit = {},
    /** The size of icons on the desktop and in the dock; see [rememberIconSizes]. */
    iconSize: Dp,
    /** The widget being resized, if any, and what its frame reports. */
    resizingId: String? = null,
    onResizeWidget: (HomeItem, CellBlock) -> Unit = { _, _ -> },
    onResizeDone: () -> Unit = {},
    /** A widget was dragged and let go, on whichever page: its resize frame can show. */
    onWidgetDropped: (HomeItem) -> Unit = {},
    /** How many cells the widget at [externalDragPoint] takes; null when that is an app. */
    externalDragSpan: () -> WidgetSpan? = { null },
    /** What stays the same about a page when the ones before it go, so it stays on screen. */
    pageKey: (Int) -> Int = { it },
    /**
     * Something is held at the right of the last page: adds a page if it should have one, and
     * answers whether it did. Given the dragged tile's id, or null for an app or dock icon.
     */
    onNewPage: (draggedId: String?) -> Boolean = { false },
    /** Nothing is being dragged any more, so a page added for it goes unless it was used. */
    onDragOver: suspend () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val items by rememberUpdatedState(homeItems)
    // A home screen tile being dragged, and where the pages are, to carry it from one to another.
    val carry = rememberTileCarry()
    var pagerRect by remember { mutableStateOf(Rect.Zero) }

    // A dock slot being carried: the dock reports the finger's position, this layer draws the icon
    // under it and hands the point to the grid so the cell it would land on lights up.
    // What is carried changes twice a drag; where the finger is changes every frame and is only
    // read while laying out, so carrying an icon never recomposes the home screen.
    var dockCarryApp by remember { mutableStateOf<AppEntry?>(null) }
    var dockCarryPointer by remember { mutableStateOf(Offset.Zero) }
    var dockRect by remember { mutableStateOf(Rect.Zero) }
    // The cell under whatever is in the air, whichever container it came from.
    var dropCell by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val ghostHalfPx = with(LocalDensity.current) { iconSize.toPx() / 2f }
    val dockFoldRadiusPx = ghostHalfPx
    val density = LocalDensity.current
    fun dockPlaces(): DockPlaces =
        dockPlacesPx(density, dockRect.width, shownDockSlots(dockSlots, appsByKey).size, grid.columns, iconSize)
    // An app from the drawer held over the dock: where it would land, and the icon it would join.
    var dockFoldId by remember { mutableStateOf<String?>(null) }
    val dockSpotFound by rememberUpdatedState(onExternalDockSpot)
    LaunchedEffect(dockSlots, appsByKey, iconSize, grid.columns) {
        snapshotFlow {
            val point = externalDragPoint()?.takeIf { dropBar?.carried?.source == DragSource.DRAWER }
            if (point == null || point.y !in dockRect.top..dockRect.bottom) return@snapshotFlow null
            DockSpot(
                foldInto = dockIconAt(dockSlots, appsByKey, dockRect, point.x, point.y, dockPlaces(), dockFoldRadiusPx)?.id,
                index = dockDropIndex(dockSlots, appsByKey, dockRect, point.x, dockPlaces()),
            )
        }.collect { spot ->
            dockFoldId = spot?.foldInto
            dockSpotFound(spot)
        }
    }
    val pageTopPx = with(density) { PageTop.toPx() }
    val edgePx = with(density) { TurnEdge.toPx() }
    val widgetEdgePx = with(density) { WidgetTurnEdge.toPx() }
    val carriedSpan by rememberUpdatedState(externalDragSpan)
    val pageKeyNow by rememberUpdatedState(pageKey)

    // Whatever is in the air, held at a side of the screen between the bar at the top and the dock,
    // turns the page.
    val heldSide by remember(density) {
        derivedStateOf {
            val point = when {
                carry.item != null -> carry.finger.takeIf { !carry.landing }
                dockCarryApp != null -> dockCarryPointer
                else -> externalDragPoint()
            }
            val widget = carry.item?.kind == HomeItemKind.WIDGET || carriedSpan() != null
            val edge = if (widget) widgetEdgePx else edgePx
            when {
                point == null || point.y !in pagerRect.top..pagerRect.bottom -> 0
                dropBar?.hot != null -> 0
                point.x < pagerRect.left + edge -> -1
                point.x > pagerRect.right - edge -> 1
                else -> 0
            }
        }
    }
    TurnPageAtEdge(
        pagerState,
        side = { heldSide },
        onTurn = {
            carry.leavePage()
            // The next page works out its own landing cell, and says nothing when it has none.
            dropCell = null
            onExternalDropCell(null)
        },
        onNewPage = { onNewPage(carry.item?.id) },
    )
    val inAir by remember { derivedStateOf { carry.item != null || dockCarryApp != null || externalDragPoint() != null } }
    val dragOver by rememberUpdatedState(onDragOver)
    LaunchedEffect(inAir) { if (!inAir) dragOver() }

    /** Glides a tile dropped on another page into its cell, and shows it there once it is saved. */
    fun land(item: HomeItem, col: Int, row: Int, landsAt: Offset) {
        val page = pagerState.targetPage
        carry.landing = true
        onDropItem(item.id, col, row, page)
        scope.launch {
            animate(Offset.VectorConverter, carry.corner, landsAt, animationSpec = TileSpring) { at, _ ->
                // Another tile may have been picked up meanwhile; this one just stops gliding then.
                if (carry.landing && carry.holds(item.id)) carry.corner = at
            }
            // Folded into another tile it is gone; refused, it is back on its own page after a moment.
            // Its page is looked up again each time: it moves up when the one it left was emptied.
            val landed = withTimeoutOrNull(DropConfirmMillis) {
                snapshotFlow { items.firstOrNull { it.id == item.id } to pagerState.targetPage }
                    .first { (now, shown) ->
                        now == null || (now.page == shown && now.col == col && now.row == row)
                    }
            }
            if (landed?.first?.kind == HomeItemKind.WIDGET) onWidgetDropped(item)
            if (carry.landing && carry.holds(item.id)) carry.finish()
        }
    }

    LaunchedEffect(dockRect) { if (dockRect.height > 0f) onDockBounds(dockRect) }

    Box(Modifier.fillMaxSize()) {
        WallpaperBackdrop()

        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = PageGutter),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onGloballyPositioned { pagerRect = it.boundsInRoot() },
            ) {
                HorizontalPager(
                    state = pagerState,
                    key = { index -> pageKeyNow(index) },
                    // Page swipes go through the home gesture layer, which also owns the feed drag;
                    // leaving the pager's own dragging on would fight it for the same touch.
                    userScrollEnabled = false,
                    // A dragged tile's own page must stay while others are shown, or the drag ends.
                    beyondViewportPageCount = if (carry.away) pages else 0,
                    modifier = Modifier.fillMaxSize(),
                ) { index ->
                    HomeGrid(
                        items = homeItems.filter { it.page == index },
                        appsByKey = appsByKey,
                        columns = grid.columns,
                        rows = grid.rows,
                        editable = !locked,
                        showLabels = showLabels,
                        showDots = showDots,
                        dots = dots,
                        onLaunch = onLaunch,
                        onOpenFolder = onOpenFolder,
                        onDropItem = { id, col, row -> onDropItem(id, col, row, index) },
                        onLongPressItem = onLongPressItem,
                        onLongPressEmpty = onLongPressEmpty,
                        onDoubleTapEmpty = onDoubleTapEmpty,
                        onRemoveItem = onRemoveItem,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = PageTop),
                        widget = widget,
                        onLaunchShortcut = onLaunchShortcut,
                        shortcutIcon = shortcutIcon,
                        onDragBegan = onDragBegan,
                        dropBar = dropBar,
                        canUninstall = { item ->
                            item.kind == HomeItemKind.APP &&
                                item.appKey?.let(appsByKey::get)?.let(canUninstall) == true
                        },
                        onUninstall = { item -> item.appKey?.let(appsByKey::get)?.let(onUninstall) },
                        homeIconSize = iconSize,
                        carry = carry,
                        pageOrigin = { pagerRect.topLeft + Offset(0f, pageTopPx) },
                        isShown = { index == pagerState.targetPage },
                        onDropAway = { item, col, row, landsAt -> land(item, col, row, landsAt) },
                        resizingId = resizingId,
                        onResizeWidget = onResizeWidget,
                        onResizeDone = onResizeDone,
                        onWidgetDropped = onWidgetDropped,
                        dragSpan = externalDragSpan,
                        dragPoint = {
                            if (index != pagerState.targetPage) {
                                null
                            } else if (dockCarryApp != null) {
                                dockCarryPointer
                            } else {
                                externalDragPoint()
                            }
                        },
                        onDragCell = { cell ->
                            if (index == pagerState.targetPage) {
                                dropCell = cell
                                onExternalDropCell(cell)
                            }
                        },
                        dockTop = if (dockRect.height > 0f) dockRect.top else null,
                        onDropOnDock = { id, x, y ->
                            val slot = dockIconAt(
                                dockSlots,
                                appsByKey,
                                dockRect,
                                x,
                                y,
                                dockPlaces(),
                                dockFoldRadiusPx,
                            )
                            if (slot != null) {
                                onFoldHomeIntoDock(id, slot.id)
                            } else {
                                onMoveHomeToDock(
                                    id,
                                    dockDropIndex(dockSlots, appsByKey, dockRect, x, dockPlaces()),
                                )
                            }
                        },
                    )
                }

                if (homeItems.isEmpty()) {
                    Text(
                        text = stringResource(R.string.home_empty_hint),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            if (pages > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(pages) { index ->
                        Box(
                            Modifier
                                .padding(horizontal = 3.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (index == pagerState.currentPage) {
                                        Color.White
                                    } else {
                                        Color.White.copy(alpha = 0.4f)
                                    },
                                ),
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { dockRect = it.boundsInRoot() },
            ) {
                Dock(
                    slots = dockSlots,
                    foldTarget = dockFoldId,
                    locked = locked,
                    appsByKey = appsByKey,
                    onLaunch = onLaunch,
                    onLongPress = onLongPressDock,
                    onReorder = onReorderDock,
                    onFold = onFoldDock,
                    onOpenFolder = onOpenDockFolder,
                    onOpenDrawer = onOpenDrawer,
                    onCarry = { carry ->
                        dockCarryApp = carry?.app
                        if (carry != null) dockCarryPointer = carry.pointer
                    },
                    onDropOnGrid = { slotId ->
                        val cell = dropCell
                        if (cell != null) onMoveDockToHome(slotId, cell.first, cell.second)
                    },
                    showDots = showDots,
                    dots = dots,
                    onDragBegan = onDragBegan,
                    iconSize = iconSize,
                    columns = grid.columns,
                    dropBar = dropBar,
                    canUninstall = canUninstall,
                    onRemove = onRemoveDockSlot,
                    onUninstall = onUninstall,
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        TileCarryPicture(carry, Modifier.fillMaxSize().zIndex(20f))

        // The carried icon floats over everything, so it stays visible outside the dock's pill.
        dockCarryApp?.let { app ->
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (dockCarryPointer.x - ghostHalfPx).roundToInt(),
                            (dockCarryPointer.y - ghostHalfPx).roundToInt(),
                        )
                    }
                    .size(iconSize)
                    .zIndex(20f),
            ) {
                AppIcon(app, Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * A light scrim over the top and bottom of the system wallpaper. The wallpaper itself is drawn by the
 * window (see MainActivity), the only way an ordinary app can show it since Android 14:
 * the wallpaper read APIs now throw. This also means a live wallpaper, or one changed in the system
 * picker, appears without the launcher reloading anything.
 */
@Composable
private fun WallpaperBackdrop() {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    // Just enough at the top for the status bar and at the bottom for the dock's
                    // icons and names, as classic launchers do; the middle is the wallpaper itself.
                    0f to Color.Black.copy(alpha = 0.22f),
                    0.2f to Color.Transparent,
                    0.75f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.32f),
                ),
            ),
    )
}

/** The space above each page's grid. */
private val PageTop = 12.dp

/** How near a side of the pages something is held to turn them; the margin beside them counts too. */
private val TurnEdge = 6.dp

/** The same for a widget, which is held by its middle and so hard to get right to the side. */
private val WidgetTurnEdge = 20.dp

/** The room around a dock icon that lights up when a drop would fold onto it. */
private val DockTileExtra = 8.dp

/** How round the press highlight of a locked dock icon is. */
private val DockHighlightCorner = 16.dp

/** Where [count] dock icons sit in a dock [widthPx] wide, in pixels: in line with the desktop's columns. */
private fun dockPlacesPx(density: Density, widthPx: Float, count: Int, columns: Int, iconSize: Dp): DockPlaces =
    with(density) {
        DockPlaces(widthPx, count, columns, CellGap.toPx(), (iconSize + DockTileExtra).toPx())
    }

/** The slots with something installed to draw; a slot for a removed app is kept but hidden. */
private fun shownDockSlots(slots: List<DockSlot>, appsByKey: Map<String, AppEntry>): List<DockSlot> =
    slots.filter { slot ->
        slot.appKey?.let(appsByKey::containsKey) == true ||
            slot.folder?.appKeys?.any(appsByKey::containsKey) == true
    }

/**
 * The dock slot whose icon is under ([x], [y]), or null in the gaps between icons or outside the
 * pill. A drop here folds; a drop in a gap reorders or inserts, so both halves of the dock's hit
 * testing use the same [DockPlaces].
 */
private fun dockIconAt(
    slots: List<DockSlot>,
    appsByKey: Map<String, AppEntry>,
    bounds: Rect,
    x: Float,
    y: Float,
    places: DockPlaces,
    foldRadiusPx: Float,
): DockSlot? {
    if (y < bounds.top || y > bounds.bottom) return null
    val shown = shownDockSlots(slots, appsByKey)
    if (shown.isEmpty()) return null
    shown.forEachIndexed { index, slot ->
        val center = bounds.left + places.center(index)
        if (abs(x - center) <= foldRadiusPx) return slot
    }
    return null
}

/**
 * Where a desktop shortcut released at [x] belongs in the stored dock list. Only installed slots are
 * drawn, so the pointer is measured across those and mapped back to the stored index; the half of a
 * slot the finger is in decides whether it lands before or after that slot.
 */
private fun dockDropIndex(
    slots: List<DockSlot>,
    appsByKey: Map<String, AppEntry>,
    bounds: Rect,
    x: Float,
    places: DockPlaces,
): Int {
    val shown = shownDockSlots(slots, appsByKey)
    if (shown.isEmpty()) return slots.size
    val at = places.insertAt(x - bounds.left)
    val neighbour = if (at == shown.size) shown.last() else shown[at]
    val stored = slots.indexOfFirst { it.id == neighbour.id }
    return if (at == shown.size) stored + 1 else stored
}

/** A dock slot in the air, drawn by HomeSurface so it can leave the dock's pill. */
private data class DockCarry(val app: AppEntry, val pointer: Offset)

/**
 * The dock, in the family's search-pill colour so it reads as chrome rather than as part of the
 * wallpaper. It holds as many slots as Home settings asks for and shrinks them past five.
 *
 * A slot is an app or a folder, as on the desktop, and it drags the same way: a floating copy
 * follows the finger. Resting beside another icon for a moment slides the icons apart to show
 * where it will land, and dropping it there moves it; holding it on another icon's middle lights
 * that icon up, and dropping it there folds the two into a folder, which is how a dock folder is
 * made. Dropped on the bar at the top it leaves the dock or its app is uninstalled. Carried clear of the dock it becomes a desktop tile or folder, landing on
 * the cell highlighted behind it. A dock folder opens its contents with a tap, a cover folder launches its
 * first app, and tapping empty dock space opens the drawer.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Dock(
    slots: List<DockSlot>,
    /** The slot an app from the drawer is held over, lit up like one a dock icon would fold into. */
    foldTarget: String?,
    /** The home screen is locked: icons open and show their menus, but can't be picked up. */
    locked: Boolean,
    appsByKey: Map<String, AppEntry>,
    onLaunch: (AppEntry) -> Unit,
    onLongPress: (DockSlot) -> Unit,
    onReorder: (String, String) -> Unit,
    onFold: (String, String) -> Unit,
    onOpenFolder: (DockSlot) -> Unit,
    onOpenDrawer: () -> Unit,
    onCarry: (DockCarry?) -> Unit,
    onDropOnGrid: (String) -> Unit,
    showDots: Boolean,
    dots: () -> Set<String>,
    onDragBegan: () -> Unit,
    /** The home screen's icon size, which the dock matches as in a classic launcher. */
    iconSize: Dp,
    /** The desktop's columns, whose outer two the dock's outer icons line up with. */
    columns: Int,
    dropBar: DropBarState?,
    canUninstall: (AppEntry) -> Boolean,
    /** A slot dropped on Remove: it leaves the dock. */
    onRemove: (DockSlot) -> Unit,
    onUninstall: (AppEntry) -> Unit,
) {
    val shown = shownDockSlots(slots, appsByKey)
    val ids = shown.map { it.id }
    var rowBounds by remember { mutableStateOf(Rect.Zero) }
    var dragId by remember { mutableStateOf<String?>(null) }
    // Where the finger is in window coordinates while a slot is carried.
    var pointer by remember { mutableStateOf<Offset?>(null) }
    // The place the carried slot would take: the others slide aside to leave it free.
    var gapAt by remember { mutableIntStateOf(-1) }
    // The place under the finger, and whether the finger is on that icon's middle (a fold).
    var hoverAt by remember { mutableIntStateOf(-1) }
    var hoverCore by remember { mutableStateOf(false) }
    // A new order just dropped, shown until the saved dock catches up so nothing jumps back.
    var pending by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(ids) { pending = null }

    val density = LocalDensity.current
    val places = dockPlacesPx(density, rowBounds.width, shown.size, columns, iconSize)
    val aboveDockPx = with(LocalDensity.current) { 4.dp.toPx() }

    val dragging = dragId
    val order = when {
        dragging != null && gapAt >= 0 -> moveKeyTo(ids, dragging, gapAt)
        else -> pending?.takeIf { it.toSet() == ids.toSet() } ?: ids
    }
    // On an icon's middle a drop folds the two; anywhere else in its place the icons make room.
    val foldAt = if (dragging != null && hoverCore && order.getOrNull(hoverAt) != dragging) hoverAt else -1

    // Resting beside an icon for a moment slides the icons apart; passing over one doesn't, so
    // the finger can still reach an icon to fold onto it.
    LaunchedEffect(dragging, hoverAt, hoverCore) {
        if (dragging == null || hoverAt < 0 || hoverCore || hoverAt == gapAt) return@LaunchedEffect
        delay(DockSlideDelayMillis)
        gapAt = hoverAt
    }

    fun placeAt(x: Float): Int = places.placeAt(x - rowBounds.left)

    fun onIconCore(x: Float, place: Int): Boolean {
        val center = rowBounds.left + places.center(place)
        return abs(x - center) <= places.slotWidth * DockFoldCore
    }

    // The classic dock: icons straight on the wallpaper, no bar behind them. Tapping the space
    // between them still opens the drawer.
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(iconSize + 24.dp)
            .onGloballyPositioned { rowBounds = it.boundsInRoot() }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onOpenDrawer,
            ),
        color = Color.Transparent,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // An emptied dock stays empty: only the wait for the apps themselves is worth a word.
            if (appsByKey.isEmpty()) {
                Text(
                    text = stringResource(R.string.loading_apps),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 18.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }
            // Measured here rather than from rowBounds, which is only known after the first layout.
            val drawn = dockPlacesPx(density, constraints.maxWidth.toFloat(), shown.size, columns, iconSize)
            val slotWidth = with(density) { drawn.slotWidth.toDp() }
            shown.forEachIndexed { index, slot ->
                val folder = slot.folder
                val folderApps = folder?.appKeys.orEmpty().mapNotNull(appsByKey::get)
                val cover = folder != null && folder.smart && folderApps.isNotEmpty()
                val app = slot.appKey?.let(appsByKey::get)
                val carried = app ?: folderApps.firstOrNull()
                val isDragging = dragId == slot.id
                // The dock shows no names, so a screen reader is told them.
                val name = when {
                    folder == null -> app?.label
                    cover -> folderApps.first().label
                    else -> folder.name
                }
                val onTap: () -> Unit = when {
                    folder == null -> ({ app?.let(onLaunch) })
                    cover -> ({ onLaunch(folderApps.first()) })
                    else -> ({ onOpenFolder(slot) })
                }
                // A cover folder shows its first app's icon, so a tap launches it; swiping up on
                // the icon opens the folder's contents, the same gesture the desktop uses.
                val coverSwipeModifier = if (cover) {
                    Modifier.coverFolderSwipe(
                        key = slot.id,
                        onOpen = { onOpenFolder(slot) },
                    )
                } else {
                    Modifier
                }
                // The carried slot stays where it started (its touch is measured from there) and
                // is hidden while the floating copy follows the finger; the others slide.
                val place = if (isDragging) index else order.indexOf(slot.id).coerceAtLeast(0)
                key(slot.id) {
                    val x by animateFloatAsState(
                        targetValue = drawn.center(place) - drawn.slotWidth / 2f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "dockSlot",
                    )
                    // This slot's own place in the window, so the finger can be followed past the
                    // dock without the tile's own offset getting in the way.
                    var tileOrigin by remember { mutableStateOf(Offset.Zero) }
                    Box(
                        Modifier
                            .offset { IntOffset(x.roundToInt(), 0) }
                            .width(slotWidth)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(iconSize + DockTileExtra)
                                .background(
                                    color = if (slot.id == foldTarget || (foldAt >= 0 && order.getOrNull(foldAt) == slot.id)) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                                    } else {
                                        Color.Transparent
                                    },
                                    shape = CircleShape,
                                )
                                .graphicsLayer { alpha = if (isDragging) 0f else 1f }
                                .onGloballyPositioned { tileOrigin = it.positionInRoot() }
                                .then(
                                    if (locked) {
                                        // Only rounds the press highlight: wide enough at the corners
                                        // that no icon shape is cut.
                                        Modifier.clip(RoundedCornerShape(DockHighlightCorner)).semantics {
                                            name?.let { contentDescription = it }
                                        }.combinedClickable(
                                            onClick = onTap,
                                            onLongClick = { onLongPress(slot) },
                                        )
                                    } else {
                                        Modifier.tileGestures(
                                            key = slot.id,
                                            name = name,
                                            onTap = onTap,
                                            onLongPress = { onLongPress(slot) },
                                            onDragStart = {
                                                onDragBegan()
                                                dragId = slot.id
                                                pointer = null
                                                gapAt = index
                                                hoverAt = index
                                                hoverCore = false
                                                dropBar?.start(
                                                    Carried(
                                                        source = DragSource.DOCK,
                                                        app = carried,
                                                        removable = true,
                                                        uninstallable = app != null && canUninstall(app),
                                                    ),
                                                )
                                            },
                                            onDrag = { position, _ ->
                                                val at = tileOrigin + position
                                                pointer = at
                                                dropBar?.track(at)
                                                carried?.let { icon -> onCarry(DockCarry(icon, at)) }
                                                if (at.y < rowBounds.top - aboveDockPx) {
                                                    // Out over the home screen: the dock closes its gap.
                                                    hoverAt = -1
                                                    hoverCore = false
                                                    gapAt = index
                                                } else {
                                                    val placeNow = placeAt(at.x)
                                                    hoverAt = placeNow
                                                    hoverCore = onIconCore(at.x, placeNow)
                                                }
                                            },
                                            onDragEnd = {
                                                val drop = pointer
                                                val draggedId = slot.id
                                                val foldInto = order.getOrNull(foldAt)?.takeIf { foldAt >= 0 }
                                                val moveTo = gapAt
                                                val newOrder = order
                                                // Above the dock the desktop takes over, on the cell that
                                                // HomeSurface has lit up.
                                                val overGrid = drop != null &&
                                                    drop.y < rowBounds.top - aboveDockPx
                                                val barAction = dropBar?.finish(drop)
                                                dragId = null
                                                pointer = null
                                                hoverAt = -1
                                                hoverCore = false
                                                gapAt = -1
                                                onCarry(null)
                                                when {
                                                    barAction == DropAction.REMOVE -> onRemove(slot)
                                                    barAction == DropAction.UNINSTALL -> app?.let(onUninstall)
                                                    overGrid -> onDropOnGrid(draggedId)
                                                    foldInto != null && foldInto != draggedId ->
                                                        onFold(draggedId, foldInto)
                                                    moveTo >= 0 && moveTo != index -> {
                                                        pending = newOrder
                                                        onReorder(draggedId, ids[moveTo])
                                                    }
                                                }
                                            },
                                        )
                                    },
                                )
                                .then(coverSwipeModifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                folder == null -> app?.let { AppIcon(it, Modifier.size(iconSize)) }
                                cover -> AppIcon(folderApps.first(), Modifier.size(iconSize))
                                else -> FolderTile(folderApps, iconSize)
                            }
                            if (showDots) {
                                DotFor(
                                    apps = if (folder != null) folderApps else listOfNotNull(app),
                                    dots = dots,
                                    modifier = Modifier.align(Alignment.TopEnd).offset(1.dp, 1.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How long the finger rests beside a dock icon before the icons slide apart for it. */
private const val DockSlideDelayMillis = 180L

/** The middle part of a dock place, as a share of its width either side, where a drop folds. */
private const val DockFoldCore = 0.24f

/**
 * Renders an app icon, falling back to the first letter when the drawable could not be loaded.
 */
@Composable
fun AppIcon(app: AppEntry, modifier: Modifier = Modifier) {
    val iconShape = rememberSystemIconShape()
    val icon = app.icon
    // Paused work apps and a locked Private Space look switched off, as in other launchers.
    Box(modifier.graphicsLayer { alpha = if (app.paused) 0.45f else 1f }) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(iconShape),
                contentScale = ContentScale.Fit,
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(iconShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = app.label.take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    overflow = TextOverflow.Clip,
                )
            }
        }
        // Work apps carry the briefcase, drawn over the icon so the icon's shape can't clip it.
        if (app.profileKind == ProfileKind.WORK) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .fillMaxSize(0.38f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Work,
                    contentDescription = stringResource(R.string.work_app),
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.fillMaxSize(0.62f),
                )
            }
        }
    }
}
