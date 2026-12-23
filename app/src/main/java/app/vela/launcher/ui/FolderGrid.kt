/**
 * The apps inside an open folder, which can be dragged to a new place or out of the folder.
 *
 * A tap opens an app and a long press shows its menu, as before. Moving the finger after the long
 * press picks the app up: the menu closes, the app follows the finger and the others slide aside to
 * make room, and letting go inside the folder keeps the new order (the first app is a cover
 * folder's cover). Dragged past the folder's edge, the app is handed to the home screen, which drops
 * it on a free cell the way a drag from the drawer does.
 *
 * Every cell is placed from its index rather than by rows of a layout, so an app moving between
 * rows keeps its composable and the finger keeps its gesture. One gesture handler covers the whole
 * grid for the same reason: a handler per cell would be dropped when its cell moves.
 */
package app.vela.launcher.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.vela.launcher.data.AppEntry
import app.vela.launcher.data.moveKeyTo
import kotlin.math.ceil
import kotlin.math.roundToInt

/** What an app inside an open folder needs besides its icon: its name and the space around both. */
private val FolderCellExtra = 40.dp

/** How a gesture's first moments ended before the long press: a tap, or something else. */
private enum class Early { TAP, OTHER }

/**
 * The open folder's apps; see the file description.
 *
 * [canDrag] is false while the home screen is locked: then a long press only shows the menu.
 * [insideFolder] says whether a point (in root coordinates) is still over the folder card.
 * [onCarryOut] is called once when a dragged app leaves the card, then [onCarryMove] with each move
 * and [onCarryEnd] when the finger lifts ([onCarryCancel] if the gesture was cut off instead).
 */
@Composable
fun FolderGrid(
    apps: List<AppEntry>,
    /** Apps per row; see [app.vela.launcher.data.folderColumns]. */
    columns: Int,
    /** Width of one app's place. */
    cellWidth: Dp,
    /** The home screen's icon size, which folders share. */
    iconSize: Dp,
    canDrag: Boolean,
    insideFolder: (Offset) -> Boolean,
    onLaunch: (AppEntry) -> Unit,
    onLongPressApp: (AppEntry) -> Unit,
    onPickedUp: () -> Unit,
    onReorder: (List<String>) -> Unit,
    onCarryOut: (AppEntry, Offset) -> Unit,
    onCarryMove: (Offset) -> Unit,
    onCarryEnd: (AppEntry) -> Unit,
    onCarryCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val saved = remember(apps) { apps.map { it.key } }
    // The order while dragging, and after letting go until the saved folder catches up with it.
    var order by remember { mutableStateOf<List<String>?>(null) }
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var grabOffset by remember { mutableStateOf(Offset.Zero) }
    var carriedOut by remember { mutableStateOf(false) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    LaunchedEffect(saved) { if (dragKey == null) order = null }

    val shown = (order ?: saved).filter { it in byKey }.let { kept -> kept + saved.filterNot { it in kept } }
    // As big as on the home screen, unless a narrow screen leaves the columns less than that.
    val shownIcon = minOf(iconSize, cellWidth - 8.dp)
    val cellHeight = shownIcon + FolderCellExtra
    val rows = ceil(shown.size / columns.toFloat()).toInt().coerceAtLeast(1)

    Box(modifier.width(cellWidth * columns)) {
        val density = LocalDensity.current
        val cellW = with(density) { cellWidth.toPx() }
        val cellH = with(density) { cellHeight.toPx() }

        // Read fresh inside the gesture, which is started once and outlives many recompositions.
        val current by rememberUpdatedState(shown)
        val currentApps by rememberUpdatedState(byKey)
        val currentSaved by rememberUpdatedState(saved)
        val dragAllowed by rememberUpdatedState(canDrag)
        val size by rememberUpdatedState(cellW to cellH)
        val perRow by rememberUpdatedState(columns)

        fun indexAt(p: Offset, clamp: Boolean): Int? {
            val (w, h) = size
            val count = current.size
            if (count == 0) return null
            if (!clamp && (p.x < 0f || p.y < 0f)) return null
            val col = (p.x / w).toInt().coerceIn(0, perRow - 1)
            val row = (p.y / h).toInt().coerceAtLeast(0)
            val index = row * perRow + col
            return if (clamp) index.coerceIn(0, count - 1) else index.takeIf { it < count }
        }

        Box(
            Modifier
                .width(cellWidth * columns)
                .height(cellHeight * rows)
                .onGloballyPositioned { coords = it }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val index = indexAt(down.position, clamp = false) ?: return@awaitEachGesture
                        val key = current[index]
                        val app = currentApps[key] ?: return@awaitEachGesture
                        val slop = viewConfiguration.touchSlop
                        val early = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                    ?: return@withTimeoutOrNull Early.OTHER
                                if (!change.pressed) {
                                    return@withTimeoutOrNull if (change.isConsumed) Early.OTHER else Early.TAP
                                }
                                // Moving first is a scroll of the folder, which the scroller handles.
                                if (change.isConsumed || (change.position - down.position).getDistance() > slop) {
                                    return@withTimeoutOrNull Early.OTHER
                                }
                            }
                        }
                        when (early) {
                            Early.TAP -> {
                                onLaunch(app)
                                return@awaitEachGesture
                            }
                            Early.OTHER -> return@awaitEachGesture
                            null -> Unit
                        }

                        // Held long enough: the menu shows, and moving on picks the app up.
                        onLongPressApp(app)
                        val (w, h) = size
                        val cellTopLeft = Offset((index % perRow) * w, (index / perRow) * h)
                        grabOffset = down.position - cellTopLeft
                        dragPos = down.position
                        var moved = false
                        var released = false
                        var outside = false
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                released = true
                                break
                            }
                            change.consume()
                            if (!dragAllowed) continue
                            val p = change.position
                            if (!moved && (p - down.position).getDistance() > slop) {
                                moved = true
                                order = current
                                dragKey = key
                                onPickedUp()
                            }
                            if (!moved) continue
                            dragPos = p
                            val root = coords?.takeIf { it.isAttached }?.localToRoot(p) ?: continue
                            if (!outside && !insideFolder(root)) {
                                outside = true
                                carriedOut = true
                                onCarryOut(app, root)
                            }
                            if (outside) {
                                onCarryMove(root)
                            } else {
                                indexAt(p, clamp = true)?.let { target ->
                                    order = moveKeyTo(order ?: current, key, target)
                                }
                            }
                        }
                        val finalOrder = order
                        dragKey = null
                        carriedOut = false
                        when {
                            outside && released -> {
                                order = null
                                onCarryEnd(app)
                            }
                            outside -> {
                                order = null
                                onCarryCancel()
                            }
                            moved && finalOrder != null && finalOrder != currentSaved -> onReorder(finalOrder)
                            else -> order = null
                        }
                    }
                },
        ) {
            shown.forEachIndexed { index, appKey ->
                val app = byKey[appKey] ?: return@forEachIndexed
                key(appKey) {
                    val target = IntOffset(
                        ((index % columns) * cellW).roundToInt(),
                        ((index / columns) * cellH).roundToInt(),
                    )
                    val settled by animateIntOffsetAsState(
                        target,
                        spring(stiffness = Spring.StiffnessMediumLow),
                        label = "folderCell",
                    )
                    val dragged = appKey == dragKey
                    FolderCell(
                        app = app,
                        iconSize = shownIcon,
                        modifier = Modifier
                            // The gesture handler above isn't seen by TalkBack, so each app says
                            // what a tap and a long press do itself.
                            .semantics(mergeDescendants = true) {
                                onClick {
                                    onLaunch(app)
                                    true
                                }
                                onLongClick {
                                    onLongPressApp(app)
                                    true
                                }
                            }
                            .offset {
                                if (dragged) {
                                    val at = dragPos - grabOffset
                                    IntOffset(at.x.roundToInt(), at.y.roundToInt())
                                } else {
                                    settled
                                }
                            }
                            .size(cellWidth, cellHeight)
                            .zIndex(if (dragged) 1f else 0f)
                            .scale(if (dragged) 1.08f else 1f)
                            .graphicsLayer { alpha = if (dragged && carriedOut) 0f else 1f },
                    )
                }
            }
        }
    }
}

/** One app in an open folder: its icon with the name underneath. */
@Composable
private fun FolderCell(app: AppEntry, iconSize: Dp, modifier: Modifier) {
    Column(modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AppIcon(app, Modifier.size(iconSize))
        Spacer(Modifier.height(6.dp))
        Text(
            text = app.label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}
