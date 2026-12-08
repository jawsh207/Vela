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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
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
import app.vela.launcher.data.HomeItem
import app.vela.launcher.data.HomeItemKind
import kotlin.math.hypot
import kotlin.math.roundToInt

private val CellGap = 6.dp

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
    dots: Set<String>,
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
) {
    val dropItem by rememberUpdatedState(onDropItem)
    val longPressItem by rememberUpdatedState(onLongPressItem)
    val longPressEmpty by rememberUpdatedState(onLongPressEmpty)
    val doubleTapEmpty by rememberUpdatedState(onDoubleTapEmpty)
    val removeItem by rememberUpdatedState(onRemoveItem)
    val openFolder by rememberUpdatedState(onOpenFolder)
    val dragCell by rememberUpdatedState(onDragCell)
    val carriedPoint by rememberUpdatedState(dragPoint)
    val dragDockTop by rememberUpdatedState(dockTop)
    val dropOnDock by rememberUpdatedState(onDropOnDock)
    var gridOrigin by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(modifier.onGloballyPositioned { gridOrigin = it.positionInRoot() }) {
        val density = LocalDensity.current
        val iconSize = homeIconSize(columns)
        val cellWidth = (maxWidth - CellGap * (columns - 1)) / columns
        // The grid owns the whole desktop, like Loom's workspace: every row gets an equal share of
        // the height rather than stopping short and leaving empty space to expand into.
        val cellHeight = ((maxHeight - CellGap * (rows - 1)) / rows).coerceAtLeast(1.dp)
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
        // Where the finger is inside the dragged tile, so a drop past the grid can be placed too.
        var dragPointer by remember { mutableStateOf<Offset?>(null) }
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

        // The trash can floats over the grid while a tile is being moved, at the bottom centre so
        // it cannot be hit by accident when a tile is dropped into the first row.
        val trashDiameter = 58.dp
        val trashRadiusPx = with(density) { trashDiameter.toPx() } / 2f
        val trashCenterX = gridWidthPx / 2f
        val trashCenterY = gridHeightPx - trashRadiusPx - with(density) { 6.dp.toPx() }

        fun tileWidthPx(item: HomeItem): Float =
            columnPx * item.spanCols + gapPx * (item.spanCols - 1)

        fun tileHeightPx(item: HomeItem): Float =
            rowPx * item.spanRows + gapPx * (item.spanRows - 1)

        /** True when the dragged tile's middle is over the trash can's circle. */
        fun overTrash(item: HomeItem, x: Float, y: Float): Boolean {
            val cx = x + tileWidthPx(item) / 2f
            val cy = y + tileHeightPx(item) / 2f
            return hypot(cx - trashCenterX, cy - trashCenterY) <= trashRadiusPx
        }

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
            val pointer = dragPointer
            val pointerX = pointer?.let { gridOrigin.x + dropX + it.x }
            val pointerY = pointer?.let { gridOrigin.y + dropY + it.y }
            val dockY = dragDockTop
            dragId = null
            dragDx = 0f
            dragDy = 0f
            dragPointer = null
            // Carried below the grid and into the dock: it moves there instead of inside a page.
            if (pointerX != null && pointerY != null && dockY != null && pointerY >= dockY) {
                dropOnDock(item.id, pointerX, pointerY)
                return
            }
            val removed = overTrash(item, dropX, dropY)
            val (col, row) = cellFor(dropX, dropY, item.spanCols, item.spanRows)
            if (removed) {
                removeItem(item.id)
            } else if (col != item.col || row != item.row) {
                glide(item.id, Offset(dropX, dropY), Offset(col * stepX, row * stepY))
                dropItem(item.id, col, row)
            } else {
                glide(item.id, Offset(dropX, dropY), Offset(item.col * stepX, item.row * stepY))
            }
        }

        // Where a shortcut dragged in from the drawer would land, if the pointer is over the grid.
        // Changes only when the finger crosses into another cell, so the highlight redraws then.
        val externalCell by remember(stepX, stepY, gridWidthPx, gridHeightPx, columns, rows) {
            derivedStateOf {
                carriedPoint()?.let { point ->
                    val local = point - gridOrigin
                    if (local.x in 0f..gridWidthPx && local.y in 0f..gridHeightPx) {
                        cellFor(local.x, local.y, 1, 1)
                    } else {
                        null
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
            Box(
                Modifier
                    .offset { IntOffset((col * stepX).roundToInt(), (row * stepY).roundToInt()) }
                    .size(
                        with(density) { (columnPx - gapPx).coerceAtLeast(0f).toDp() },
                        with(density) { (rowPx - gapPx).coerceAtLeast(0f).toDp() },
                    )
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
            )
        }

        val draggedItem = items.firstOrNull { it.id == dragId }
        // Worked out from the finger as derived values: the grid redraws only when the landing
        // cell or the bin's state changes, not on every pixel of the drag.
        val dragBlock by remember(draggedItem, stepX, stepY, columns, rows) {
            derivedStateOf {
                draggedItem?.let { cellFor(it.col * stepX + dragDx, it.row * stepY + dragDy, it.spanCols, it.spanRows) }
            }
        }
        val trashActive by remember(draggedItem, stepX, stepY, trashCenterX, trashCenterY) {
            derivedStateOf {
                draggedItem != null && overTrash(draggedItem, draggedItem.col * stepX + dragDx, draggedItem.row * stepY + dragDy)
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

            Surface(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (trashCenterX - trashRadiusPx).roundToInt(),
                            (trashCenterY - trashRadiusPx).roundToInt(),
                        )
                    }
                    .size(trashDiameter)
                    .zIndex(2f),
                shape = CircleShape,
                color = if (trashActive) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.94f)
                },
                contentColor = if (trashActive) {
                    MaterialTheme.colorScheme.onError
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.remove),
                        modifier = Modifier.size(24.dp),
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
                            if (isDragging) {
                                scaleX = 1.06f
                                scaleY = 1.06f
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
                        dragPointer = null
                    }
                    val moveBy: (Offset, Offset) -> Unit = { position, delta ->
                        dragPointer = position
                        dragDx += delta.x
                        dragDy += delta.y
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
                        !editable -> Modifier.combinedClickable(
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
    }
}

/** The home screen's icon size for a grid this many columns wide; the dock uses it too. */
internal fun homeIconSize(columns: Int): Dp = when {
    columns >= 7 -> 36.dp
    columns == 6 -> 40.dp
    columns == 5 -> 46.dp
    else -> 54.dp
}

/** How tiles glide into place: quick, with no bounce past the cell. */
private val TileSpring = spring<Offset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/** How long a dropped tile waits for the saved layout before gliding back to its own cell. */
private const val DropConfirmMillis = 700L

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeCell(
    item: HomeItem,
    appsByKey: Map<String, AppEntry>,
    iconSize: Dp,
    gestureModifier: Modifier,
    showLabels: Boolean,
    showDots: Boolean,
    dots: Set<String>,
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
                    if (showDots && app != null && app.packageName in dots) {
                        NotificationDot(
                            Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 2.dp, y = (-2).dp),
                        )
                    }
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
                        if (showDots && apps.any { it.packageName in dots }) {
                            NotificationDot(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 2.dp, y = (-2).dp),
                            )
                        }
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
                        if (showDots && apps.any { it.packageName in dots }) {
                            NotificationDot(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 2.dp, y = (-2).dp),
                            )
                        }
                    }
                    if (showLabels) HomeLabel(folder?.name ?: stringResource(R.string.folder))
                }
            }
        }
    }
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
        Column(
            Modifier
                .fillMaxSize()
                .padding(if (apps.size <= 1) 0.dp else iconSize * 0.2f),
            verticalArrangement = Arrangement.spacedBy(iconSize * 0.06f),
        ) {
            if (visible.size <= 1) {
                visible.firstOrNull()?.let { app ->
                    AppIcon(app, Modifier.fillMaxSize())
                }
            } else {
                visible.chunked(2).forEach { row ->
                    Row(
                        Modifier
                            .weight(1f)
                            .fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(iconSize * 0.06f),
                    ) {
                        row.forEach { app ->
                            AppIcon(app, Modifier.weight(1f).fillMaxHeight())
                        }
                        repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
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
            .padding(top = 6.dp)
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
