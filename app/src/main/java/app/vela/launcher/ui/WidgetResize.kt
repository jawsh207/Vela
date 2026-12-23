/**
 * Resizing a widget on the home screen: a frame around it with a handle on each side, dragged a cell
 * at a time, as in Loom. Tapping anywhere outside the handles ends it.
 */
package app.vela.launcher.ui

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.vela.launcher.R
import app.vela.launcher.data.CellBlock
import app.vela.launcher.data.HomeItem
import app.vela.launcher.data.ResizeEdge
import app.vela.launcher.data.resizedBlock
import kotlin.math.roundToInt

/**
 * The frame and handles for [item], laid over its page. [items] are the page's items, which it can't
 * grow over. [stepX] and [stepY] are the distance from one cell to the next and [gapPx] the space
 * between two, in pixels. [onResize] is called when a handle is let go with a new size.
 */
@Composable
fun WidgetResizeFrame(
    item: HomeItem,
    items: List<HomeItem>,
    columns: Int,
    rows: Int,
    stepX: Float,
    stepY: Float,
    gapPx: Float,
    onResize: (CellBlock) -> Unit,
    onDone: () -> Unit,
) {
    val itemNow by rememberUpdatedState(item)
    val itemsNow by rememberUpdatedState(items)
    val resize by rememberUpdatedState(onResize)
    val done by rememberUpdatedState(onDone)
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    val current = CellBlock(item.col, item.row, item.spanCols, item.spanRows)
    // Where the frame has been dragged to; cleared once the widget has the size, or was refused it.
    var dragged by remember { mutableStateOf<CellBlock?>(null) }
    LaunchedEffect(current) { dragged = null }
    val shown = dragged ?: current

    fun grow(edge: ResizeEdge, cells: Int): Boolean {
        val next = resizedBlock(items, item, edge, cells, columns, rows)
        if (next == current) return false
        onResize(next)
        return true
    }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { done() } },
    ) {
        val left by animateIntAsState((shown.col * stepX).roundToInt(), label = "resizeLeft")
        val top by animateIntAsState((shown.row * stepY).roundToInt(), label = "resizeTop")
        val width by animateIntAsState((shown.spanCols * stepX - gapPx).roundToInt(), label = "resizeWidth")
        val height by animateIntAsState((shown.spanRows * stepY - gapPx).roundToInt(), label = "resizeHeight")
        val hint = stringResource(R.string.resize_widget_hint)
        // The same without dragging, for TalkBack's actions menu.
        val actions = listOf(
            CustomAccessibilityAction(stringResource(R.string.resize_wider)) {
                grow(ResizeEdge.RIGHT, 1) || grow(ResizeEdge.LEFT, -1)
            },
            CustomAccessibilityAction(stringResource(R.string.resize_narrower)) { grow(ResizeEdge.RIGHT, -1) },
            CustomAccessibilityAction(stringResource(R.string.resize_taller)) {
                grow(ResizeEdge.BOTTOM, 1) || grow(ResizeEdge.TOP, -1)
            },
            CustomAccessibilityAction(stringResource(R.string.resize_shorter)) { grow(ResizeEdge.BOTTOM, -1) },
            CustomAccessibilityAction(stringResource(R.string.done)) {
                onDone()
                true
            },
        )
        Box(
            Modifier
                .offset { IntOffset(left, top) }
                .size(with(density) { width.toDp() }, with(density) { height.toDp() })
                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(18.dp))
                .semantics {
                    contentDescription = hint
                    customActions = actions
                },
        ) {
            ResizeEdge.entries.forEach { edge ->
                Box(
                    Modifier
                        .align(
                            when (edge) {
                                ResizeEdge.LEFT -> Alignment.CenterStart
                                ResizeEdge.TOP -> Alignment.TopCenter
                                ResizeEdge.RIGHT -> Alignment.CenterEnd
                                ResizeEdge.BOTTOM -> Alignment.BottomCenter
                            },
                        )
                        .size(HandleTouch)
                        .pointerInput(edge, stepX, stepY, columns, rows) {
                            var moved = Offset.Zero
                            detectDragGestures(
                                onDragStart = { moved = Offset.Zero },
                                onDrag = { change, amount ->
                                    change.consume()
                                    moved += amount
                                    val cells = when (edge) {
                                        ResizeEdge.LEFT, ResizeEdge.RIGHT -> moved.x / stepX
                                        ResizeEdge.TOP, ResizeEdge.BOTTOM -> moved.y / stepY
                                    }.roundToInt()
                                    val next = resizedBlock(itemsNow, itemNow, edge, cells, columns, rows)
                                    if (next != dragged) {
                                        if (dragged != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                        dragged = next
                                    }
                                },
                                onDragEnd = {
                                    dragged?.takeIf { it != blockOf(itemNow) }?.let(resize) ?: run { dragged = null }
                                },
                                onDragCancel = { dragged = null },
                            )
                        },
                    contentAlignment = when (edge) {
                        ResizeEdge.LEFT -> Alignment.CenterStart
                        ResizeEdge.TOP -> Alignment.TopCenter
                        ResizeEdge.RIGHT -> Alignment.CenterEnd
                        ResizeEdge.BOTTOM -> Alignment.BottomCenter
                    },
                ) {
                    // Inside the frame rather than across it, so the page's edge never cuts it off.
                    Box(Modifier.size(HandleDot).background(MaterialTheme.colorScheme.primary, CircleShape))
                }
            }
        }
    }
}

private fun blockOf(item: HomeItem) = CellBlock(item.col, item.row, item.spanCols, item.spanRows)

/** How much of the frame around a handle answers to a finger, and how much of that is drawn. */
private val HandleTouch = 44.dp
private val HandleDot = 16.dp
