/**
 * The desktop: a grid of cells holding app shortcuts, folders and widgets, sized by Home settings.
 *
 * Placement is absolute rather than a LazyVerticalGrid because dragging needs to know where every
 * tile sits in pixels. Long-press drags a tile; dropping it on another app or folder folds them
 * into a folder (see resolveHomeDrop). Smart folders use the first app's icon and consume an upward
 * swipe, so the home gesture behind them does not also open the drawer. A locked home screen keeps
 * taps and long-press menus but drops the drag and the empty-space actions that change the layout.
 */
package app.vela.launcher.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Animatable
import app.vela.launcher.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.CellBlock
import app.vela.launcher.data.HomeItem
import app.vela.launcher.data.HomeItemKind
import app.vela.launcher.data.IconSizing
import app.vela.launcher.data.landingCell
import app.vela.launcher.data.nearestFreeCell
import kotlin.math.roundToInt

/** The space between the desktop's cells. */
internal val CellGap = 6.dp

/** The space between an icon and its name. */
private val LabelGap = 6.dp

/** One desktop page: its tiles in their cells, with dragging, dropping and folding. */
@Composable
fun HomeGrid(
    items: List<HomeItem>,
    appsByKey: Map<String, AppEntry>,
    columns: Int,
    rows: Int,
    editable: Boolean,
    showLabels: Boolean,
    showDots: Boolean,
    /** The apps with a notification. A function, so that only a dot that changes is drawn again. */
    dots: () -> Set<String>,
    onLaunch: (AppEntry) -> Unit,
    onOpenFolder: (HomeItem) -> Unit,
    onDropItem: (String, Int, Int) -> Unit,
    onLongPressItem: (HomeItem) -> Unit,
    onLongPressEmpty: () -> Unit,
    onDoubleTapEmpty: () -> Unit,
    onRemoveItem: (String) -> Unit,
    modifier: Modifier = Modifier,
    widget: @Composable (HomeItem) -> Unit,
    /**
     * Where an icon carried in from the drawer or dock is, in window coordinates, or null. Read
     * as a function so following the finger never recomposes the page.
     */
    dragPoint: () -> Offset? = { null },
    /** How many cells what is carried in takes, when it is a widget from the picker. */
    dragSpan: () -> WidgetSpan? = { null },
    onDragCell: (Pair<Int, Int>?) -> Unit = {},
    /** The dock's top edge in window coordinates; a tile carried below it is dropped there. */
    dockTop: Float? = null,
    onDropOnDock: (id: String, x: Float, y: Float) -> Unit = { _, _, _ -> },
    /** Starts a pinned shortcut that was tapped. */
    onLaunchShortcut: (HomeItem) -> Unit = {},
    /** A pinned shortcut's icon, when the app still publishes it. */
    shortcutIcon: (HomeItem) -> ImageBitmap? = { null },
    /** A tile was picked up to move: its long-press menu should close, as in other launchers. */
    onDragBegan: () -> Unit = {},
    /** The bar at the top of the screen that a dragged tile can be dropped on to remove or uninstall. */
    dropBar: DropBarState? = null,
    /** Whether a tile's app can be uninstalled; only plain app tiles ever can. */
    canUninstall: (HomeItem) -> Boolean = { false },
    /** A tile was dropped on Uninstall: ask Android to uninstall its app. */
    onUninstall: (HomeItem) -> Unit = {},
    /** The home screen's icon size; see [rememberIconSizes]. */
    homeIconSize: Dp,
    /** The dragged tile, shared by all pages so it can go from one to another. */
    carry: TileCarry,
    /** Where a page's grid starts, in window coordinates, once the pages are still. */
    pageOrigin: () -> Offset,
    /** Whether this is the page on screen, or the one being turned to. */
    isShown: () -> Boolean,
    /** A tile that has left its page was let go over that cell of the page on screen. */
    onDropAway: (item: HomeItem, col: Int, row: Int, landsAt: Offset) -> Unit,
    /** The widget being resized, if any, and what its frame reports. */
    resizingId: String? = null,
    onResizeWidget: (HomeItem, CellBlock) -> Unit = { _, _ -> },
    onResizeDone: () -> Unit = {},
    /** A widget was dragged and let go on its own page: its resize frame can show. */
    onWidgetDropped: (HomeItem) -> Unit = {},
) {
    val dropAway by rememberUpdatedState(onDropAway)
    val dropItem by rememberUpdatedState(onDropItem)
    val longPressItem by rememberUpdatedState(onLongPressItem)
    val longPressEmpty by rememberUpdatedState(onLongPressEmpty)
    val doubleTapEmpty by rememberUpdatedState(onDoubleTapEmpty)
    val removeItem by rememberUpdatedState(onRemoveItem)
    val openFolder by rememberUpdatedState(onOpenFolder)
    val dragCell by rememberUpdatedState(onDragCell)
    val carriedPoint by rememberUpdatedState(dragPoint)
    val carriedSpan by rememberUpdatedState(dragSpan)
    val widgetDropped by rememberUpdatedState(onWidgetDropped)
    val itemsNow by rememberUpdatedState(items)
    val dragDockTop by rememberUpdatedState(dockTop)
    val dropOnDock by rememberUpdatedState(onDropOnDock)
    val uninstall by rememberUpdatedState(onUninstall)
    val uninstallable by rememberUpdatedState(canUninstall)
    var gridOrigin by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(modifier.onGloballyPositioned { gridOrigin = it.positionInRoot() }) {
        val density = LocalDensity.current
        val cellWidth = (maxWidth - CellGap * (columns - 1)) / columns
        // The grid owns the whole desktop, like Loom's workspace: every row gets an equal share of
        // the height rather than stopping short and leaving empty space to expand into.
        val cellHeight = ((maxHeight - CellGap * (rows - 1)) / rows).coerceAtLeast(1.dp)
        // The name under an icon takes its line and the padding above it (see HomeLabel).
        val labelHeight = if (showLabels) {
            with(density) { MaterialTheme.typography.labelMedium.lineHeight.toDp() } + LabelGap
        } else {
            0.dp
        }
        val iconSize = IconSizing.inCell(homeIconSize.value, cellHeight.value, labelHeight.value).dp
        val gapPx = with(density) { CellGap.toPx() }
        val columnPx = with(density) { cellWidth.toPx() }
        val rowPx = with(density) { cellHeight.toPx() }
        val stepX = columnPx + gapPx
        val stepY = rowPx + gapPx
        val gridWidthPx = with(density) { maxWidth.toPx() }
        val gridHeightPx = with(density) { maxHeight.toPx() }

        var dragId by remember { mutableStateOf<String?>(null) }
        var dragDx by remember { mutableFloatStateOf(0f) }
        var dragDy by remember { mutableFloatStateOf(0f) }
        // Each tile's drawn position. Tiles glide to their cell rather than jump: after a drop, a
        // grid change or another tile's fold. [homes] is each tile's saved cell as last laid out.
        val scope = rememberCoroutineScope()
        val positions = remember { HashMap<String, Animatable<Offset, AnimationVector2D>>() }
        val homes = remember { HashMap<String, Offset>() }

        fun cellFor(x: Float, y: Float, spanCols: Int, spanRows: Int): Pair<Int, Int> {
            val col = (x / stepX).roundToInt().coerceIn(0, maxOf(0, columns - spanCols))
            val row = (y / stepY).roundToInt().coerceIn(0, maxOf(0, rows - spanRows))
            return col to row
        }

        /** The cell a tile of this grid's page, or a visitor to it, lands on from (x, y); see [landingCell]. */
        fun landingFor(item: HomeItem, x: Float, y: Float): Pair<Int, Int>? {
            val (col, row) = cellFor(x, y, item.spanCols, item.spanRows)
            return landingCell(item, itemsNow, col, row, columns, rows)
        }

        fun tileWidthPx(item: HomeItem): Float =
            columnPx * item.spanCols + gapPx * (item.spanCols - 1)

        fun tileHeightPx(item: HomeItem): Float =
            rowPx * item.spanRows + gapPx * (item.spanRows - 1)

        /**
         * Glides a dropped tile from where the finger left it to [target]. If the saved layout
         * hasn't moved it there shortly after (a refused drop), it glides back to its own cell.
         */
        fun glide(id: String, from: Offset, target: Offset) {
            val position = positions[id] ?: return
            // Started at once, so the tile is at the finger in the same frame the drag ends.
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                position.snapTo(from)
                position.animateTo(target, TileSpring)
                delay(DropConfirmMillis)
                homes[id]?.let { home -> if (home != position.value) position.animateTo(home, TileSpring) }
            }
        }

        fun finishDrag(item: HomeItem) {
            val dropX = item.col * stepX + dragDx
            val dropY = item.row * stepY + dragDy
            val pointerX = carry.finger?.x
            val pointerY = carry.finger?.y
            val away = carry.away
            // Kept by the carry when it lands on another page, until the layout has it there.
            if (!away) carry.finish()
            val dockY = dragDockTop
            dragId = null
            dragDx = 0f
            dragDy = 0f
            // Dropped on the bar at the top: removed, or handed to Android to uninstall (the tile
            // goes back to its cell meanwhile, and leaves only if the app does).
            val barAction = dropBar?.finish(
                if (pointerX != null && pointerY != null) Offset(pointerX, pointerY) else null,
            )
            when (barAction) {
                DropAction.REMOVE -> {
                    carry.finish()
                    removeItem(item.id)
                    return
                }
                DropAction.UNINSTALL -> {
                    carry.finish()
                    glide(item.id, Offset(dropX, dropY), Offset(item.col * stepX, item.row * stepY))
                    uninstall(item)
                    return
                }
                null -> Unit
            }
            // Carried below the grid and into the dock: it moves there instead of inside a page.
            if (pointerX != null && pointerY != null && dockY != null && pointerY >= dockY) {
                carry.finish()
                dropOnDock(item.id, pointerX, pointerY)
                return
            }
            if (away) {
                val local = carry.corner - pageOrigin()
                // With no room at all it is let go where it is, to be refused with the reason.
                val (col, row) = landingFor(item, local.x, local.y)
                    ?: cellFor(local.x, local.y, item.spanCols, item.spanRows)
                dropAway(item, col, row, pageOrigin() + Offset(col * stepX, row * stepY))
                return
            }
            if (item.kind == HomeItemKind.WIDGET) widgetDropped(item)
            val (col, row) = landingFor(item, dropX, dropY) ?: (item.col to item.row)
            if (col != item.col || row != item.row) {
                glide(item.id, Offset(dropX, dropY), Offset(col * stepX, row * stepY))
                dropItem(item.id, col, row)
            } else {
                glide(item.id, Offset(dropX, dropY), Offset(item.col * stepX, item.row * stepY))
            }
        }

        // Where something carried in would land, if the pointer is over the grid: an icon in the
        // cell under it, a widget on the nearest space that is free.
        // Changes only when the finger crosses into another cell, so the highlight redraws then.
        val externalCell by remember(stepX, stepY, gridWidthPx, gridHeightPx, columns, rows) {
            derivedStateOf {
                carriedPoint()?.let { point ->
                    val local = point - pageOrigin()
                    if (local.x !in 0f..gridWidthPx || local.y !in 0f..gridHeightPx) return@let null
                    val span = carriedSpan()
                    val cols = span?.cols ?: 1
                    val rowsTaken = span?.rows ?: 1
                    // It is held by its middle, and a cell is counted from its corner.
                    val (col, row) = cellFor(
                        local.x - (stepX * cols - gapPx) / 2f,
                        local.y - (stepY * rowsTaken - gapPx) / 2f,
                        cols,
                        rowsTaken,
                    )
                    if (span == null) {
                        col to row
                    } else {
                        val page = itemsNow.firstOrNull()?.page ?: 0
                        nearestFreeCell(itemsNow, col, row, cols, rowsTaken, columns, rows, page)
                    }
                }
            }
        }
        LaunchedEffect(Unit) { snapshotFlow { externalCell }.collect { dragCell(it) } }

        // Anything not covered by a tile: long-press for the desktop menu, double-tap to lock.
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(stepX, stepY) {
                    detectTapGestures(
                        onLongPress = { longPressEmpty() },
                        onDoubleTap = { doubleTapEmpty() },
                    )
                },
        )

        externalCell?.let { (col, row) ->
            val span = carriedSpan()
            Box(
                Modifier
                    .offset { IntOffset((col * stepX).roundToInt(), (row * stepY).roundToInt()) }
                    .size(
                        with(density) { (stepX * (span?.cols ?: 1) - 2 * gapPx).coerceAtLeast(0f).toDp() },
                        with(density) { (stepY * (span?.rows ?: 1) - 2 * gapPx).coerceAtLeast(0f).toDp() },
                    )
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
            )
        }

        // The tile being dragged in this page, or one from another page that was carried here.
        val visitor = carry.away && !carry.landing && isShown()
        val draggedItem = if (carry.away) {
            carry.item.takeIf { visitor }
        } else {
            items.firstOrNull { it.id == dragId }
        }
        // Worked out from the finger as derived values: the grid redraws only when the landing
        // cell changes, not on every pixel of the drag.
        val dragBlock by remember(draggedItem, visitor, stepX, stepY, columns, rows) {
            derivedStateOf {
                draggedItem?.let {
                    if (visitor) {
                        val local = carry.corner - pageOrigin()
                        landingFor(it, local.x, local.y)
                    } else {
                        landingFor(it, it.col * stepX + dragDx, it.row * stepY + dragDy)
                    }
                }
            }
        }
        if (draggedItem != null) {
            // A faint outline of every cell, and a slightly stronger block where the tile will land.
            Canvas(Modifier.matchParentSize()) {
                val corner = CornerRadius(18.dp.toPx())
                for (row in 0 until rows) {
                    for (col in 0 until columns) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.18f),
                            topLeft = Offset(col * stepX, row * stepY),
                            size = Size(
                                (columnPx - gapPx).coerceAtLeast(0f),
                                (rowPx - gapPx).coerceAtLeast(0f),
                            ),
                            cornerRadius = corner,
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                }
                dragBlock?.let { (col, row) ->
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.20f),
                        topLeft = Offset(col * stepX, row * stepY),
                        size = Size(
                            (tileWidthPx(draggedItem) - gapPx).coerceAtLeast(0f),
                            (tileHeightPx(draggedItem) - gapPx).coerceAtLeast(0f),
                        ),
                        cornerRadius = corner,
                    )
                }
            }

        }

        items.forEach { item ->
            val isDragging = dragId == item.id
            val width = with(density) { (columnPx * item.spanCols + gapPx * (item.spanCols - 1)).toDp() }
            val height = with(density) { (rowPx * item.spanRows + gapPx * (item.spanRows - 1)).toDp() }

            key(item.id) {
                val home = Offset(item.col * stepX, item.row * stepY)
                val position = remember { Animatable(home, Offset.VectorConverter) }
                DisposableEffect(item.id) {
                    positions[item.id] = position
                    onDispose {
                        // Gone in mid-drag (uninstalled, say): its drag will never end by itself.
                        if (dragId == item.id) carry.finish()
                        positions.remove(item.id)
                        homes.remove(item.id)
                    }
                }
                SideEffect { homes[item.id] = home }
                // A tile whose saved cell changed (a drop, a grid change) glides there.
                LaunchedEffect(home) {
                    if (dragId != item.id) position.animateTo(home, TileSpring)
                }
                Box(
                    Modifier
                        // Read while laying out only: following the finger never recomposes.
                        .offset {
                            val at = if (dragId == item.id) {
                                Offset(home.x + dragDx, home.y + dragDy)
                            } else {
                                position.value
                            }
                            IntOffset(at.x.roundToInt(), at.y.roundToInt())
                        }
                        .size(width, height)
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            // Not once it is drawn by the carry: it would skew the finger's position.
                            if (isDragging && !carry.away) {
                                scaleX = TileLift
                                scaleY = TileLift
                            }
                        }
                        .drawWithContent {
                            // A dragged tile is recorded from the start, so its picture is ready
                            // when a page turns; from then on only the picture is seen.
                            if (carry.holds(item.id)) {
                                carry.picture.record { this@drawWithContent.drawContent() }
                                if (!carry.away) drawLayer(carry.picture)
                            } else {
                                drawContent()
                            }
                        },
                ) {
                    val folderApps = item.folder?.appKeys.orEmpty().mapNotNull(appsByKey::get)
                    val onTap: () -> Unit = when {
                        item.kind == HomeItemKind.WIDGET -> ({})
                        item.kind == HomeItemKind.SHORTCUT -> ({ onLaunchShortcut(item) })
                        item.kind == HomeItemKind.FOLDER && item.folder?.smart == true &&
                            folderApps.isNotEmpty() -> ({ onLaunch(folderApps.first()) })
                        item.kind == HomeItemKind.FOLDER -> ({ onOpenFolder(item) })
                        else -> ({ item.appKey?.let(appsByKey::get)?.let(onLaunch) })
                    }
                    val startDrag = {
                        onDragBegan()
                        dragId = item.id
                        dragDx = 0f
                        dragDy = 0f
                        carry.start(item, Size(tileWidthPx(item), tileHeightPx(item)))
                        dropBar?.start(
                            Carried(
                                source = DragSource.HOME,
                                app = item.appKey?.let(appsByKey::get),
                                removable = true,
                                uninstallable = uninstallable(item),
                            ),
                        )
                        Unit
                    }
                    val moveBy: (Offset, Offset) -> Unit = { position, delta ->
                        dragDx += delta.x
                        dragDy += delta.y
                        val corner = gridOrigin + home + Offset(dragDx, dragDy)
                        carry.moved(delta, cornerNow = corner, fingerNow = corner + position)
                        carry.finger?.let { finger -> dropBar?.track(finger) }
                    }
                    // What a screen reader calls a tile that shows no name.
                    val unavailable = stringResource(R.string.unavailable_app)
                    val name = if (showLabels) {
                        null
                    } else {
                        when (item.kind) {
                            HomeItemKind.APP -> item.appKey?.let(appsByKey::get)?.label ?: unavailable
                            HomeItemKind.FOLDER -> item.folder?.name
                            HomeItemKind.SHORTCUT -> item.shortcut?.label
                            HomeItemKind.WIDGET -> null
                        }
                    }
                    val moveModifier = when {
                        // A widget takes its own touches; only the long press belongs to the grid.
                        item.kind == HomeItemKind.WIDGET && editable -> Modifier.widgetGestures(
                            key = item.id,
                            onLongPress = { longPressItem(item) },
                            onDragStart = startDrag,
                            onDrag = { position, delta -> moveBy(position, delta) },
                            onDragEnd = { finishDrag(item) },
                        )
                        item.kind == HomeItemKind.WIDGET -> Modifier
                        !editable -> Modifier.semantics { name?.let { contentDescription = it } }.combinedClickable(
                            onClick = onTap,
                            onLongClick = { longPressItem(item) },
                        )
                        else -> Modifier.tileGestures(
                            key = item.id,
                            onTap = onTap,
                            onLongPress = { longPressItem(item) },
                            onDragStart = startDrag,
                            onDrag = { position, delta -> moveBy(position, delta) },
                            onDragEnd = { finishDrag(item) },
                            name = name,
                        )
                    }

                    val smartSwipeModifier = if (item.kind == HomeItemKind.FOLDER &&
                        item.folder?.smart == true
                    ) {
                        Modifier.coverFolderSwipe(
                            key = item.id,
                            onOpen = { openFolder(item) },
                        )
                    } else {
                        Modifier
                    }

                    HomeCell(
                        item = item,
                        appsByKey = appsByKey,
                        iconSize = iconSize,
                        gestureModifier = moveModifier.then(smartSwipeModifier),
                        showLabels = showLabels,
                        showDots = showDots,
                        dots = dots,
                        onOpenFolder = onOpenFolder,
                        widget = widget,
                        shortcutIcon = shortcutIcon,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        items.firstOrNull { it.id == resizingId }?.let { widgetItem ->
            Box(Modifier.matchParentSize().zIndex(2f)) {
                WidgetResizeFrame(
                    item = widgetItem,
                    items = items,
                    columns = columns,
                    rows = rows,
                    stepX = stepX,
                    stepY = stepY,
                    gapPx = gapPx,
                    onResize = { block -> onResizeWidget(widgetItem, block) },
                    onDone = onResizeDone,
                )
            }
        }
    }
}

/** How tiles glide into place: quick, with no bounce past the cell. */
internal val TileSpring = spring<Offset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/** How long a dropped tile waits for the saved layout before gliding back to its own cell. */
internal const val DropConfirmMillis = 700L

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeCell(
    item: HomeItem,
    appsByKey: Map<String, AppEntry>,
    iconSize: Dp,
    gestureModifier: Modifier,
    showLabels: Boolean,
    showDots: Boolean,
    /** The apps with a notification. A function, so that only a dot that changes is drawn again. */
    dots: () -> Set<String>,
    onOpenFolder: (HomeItem) -> Unit,
    widget: @Composable (HomeItem) -> Unit,
    shortcutIcon: (HomeItem) -> ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    when (item.kind) {
        HomeItemKind.SHORTCUT -> {
            val label = item.shortcut?.label.orEmpty()
            val icon = shortcutIcon(item)
            Column(
                modifier.then(gestureModifier),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val shape = rememberSystemIconShape()
                if (icon != null) {
                    Image(
                        bitmap = icon,
                        contentDescription = null,
                        modifier = Modifier
                            .size(iconSize)
                            .clip(shape),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Box(
                        Modifier
                            .size(iconSize)
                            .clip(shape)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                if (showLabels) HomeLabel(label)
            }
        }

        // The gesture sits on the container, not on an overlay: a widget's own buttons, lists and
        // taps must reach it, and only a long press belongs to the grid.
        HomeItemKind.WIDGET -> Box(modifier.then(gestureModifier)) {
            widget(item)
        }

        HomeItemKind.APP -> {
            val app = item.appKey?.let(appsByKey::get)
            Column(
                modifier.then(gestureModifier),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box {
                    if (app != null) {
                        AppIcon(app, Modifier.size(iconSize))
                    } else {
                        Box(
                            Modifier
                                .size(iconSize)
                                .clip(rememberSystemIconShape())
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        )
                    }
                    if (showDots && app != null) DotFor(listOf(app), dots, Modifier.align(Alignment.TopEnd).offset(2.dp, (-2).dp))
                }
                if (showLabels) HomeLabel(app?.label ?: stringResource(R.string.unavailable_app))
            }
        }

        HomeItemKind.FOLDER -> {
            val folder = item.folder
            val apps = folder?.appKeys.orEmpty().mapNotNull(appsByKey::get)
            val smart = folder?.smart == true && apps.isNotEmpty()
            if (smart) {
                val first = apps.first()
                Column(
                    modifier.then(gestureModifier),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // Like Loom's cover folder: the tile is just the cover app's icon, nothing else.
                    Box {
                        AppIcon(first, Modifier.size(iconSize))
                        if (showDots) DotFor(apps, dots, Modifier.align(Alignment.TopEnd).offset(2.dp, (-2).dp))
                    }
                    if (showLabels) {
                        HomeLabel(
                            coverLabel = folder?.name,
                            appLabel = first.label,
                        )
                    }
                }
            } else {
                Column(
                    modifier.then(gestureModifier),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box {
                        FolderTile(apps, iconSize)
                        if (showDots) DotFor(apps, dots, Modifier.align(Alignment.TopEnd).offset(2.dp, (-2).dp))
                    }
                    if (showLabels) HomeLabel(folder?.name ?: stringResource(R.string.folder))
                }
            }
        }
    }
}

/** The dot on an icon that stands for [apps], while one of them has a notification. */
@Composable
internal fun DotFor(apps: List<AppEntry>, dots: () -> Set<String>, modifier: Modifier) {
    val notified = dots()
    if (apps.any { it.tabKey in notified }) NotificationDot(modifier)
}

/** A folder's tile: a small grid of the first apps inside it. */
@Composable
internal fun FolderTile(apps: List<AppEntry>, iconSize: Dp) {
    // The classic folder icon: a light disc (or rounded square, to go with squarer icon shapes)
    // with up to four small icons inside, the platform launcher's pairing of shapes.
    Surface(
        modifier = Modifier.size(iconSize),
        shape = rememberFolderShape(),
        color = searchBarColor().copy(alpha = 0.9f),
    ) {
        val visible = apps.take(4)
        if (visible.size <= 1) {
            visible.firstOrNull()?.let { app -> AppIcon(app, Modifier.fillMaxSize()) }
        } else {
            // Each small icon is a quarter of the space; rows are centred, so two apps sit side by
            // side in the middle and a third sits centred under them, instead of leaving a hole.
            val gap = iconSize * 0.06f
            val inset = iconSize * 0.2f
            val mini = (iconSize - inset * 2 - gap) / 2
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(inset),
                verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                visible.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEach { app -> AppIcon(app, Modifier.size(mini)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .padding(top = LabelGap)
            .padding(horizontal = 2.dp),
        style = MaterialTheme.typography.labelMedium.copy(
            shadow = Shadow(color = Color.Black.copy(alpha = 0.7f), blurRadius = 8f),
        ),
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
}

/**
 * A cover folder has a name too, but an untouched folder is called "Folder"; showing that under an
 * app's icon would be noise, so an unnamed cover folder takes the cover app's own label.
 */
@Composable
private fun HomeLabel(coverLabel: String?, appLabel: String) {
    val shown = coverLabel?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals(stringResource(R.string.folder), ignoreCase = true) }
        ?: appLabel
    HomeLabel(shown)
}
